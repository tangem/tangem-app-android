package com.tangem.feature.swap.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.feature.swap.analytics.SwapEvents
import com.tangem.feature.swap.analytics.SwapEvents.FeeTokenKind
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.fee.TransactionFeeResult
import com.tangem.feature.swap.domain.models.ui.SwapFee
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createToken
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

/** Where [SwapModel] sends the max fee coverage timing events: Amount Ready, Fee Loaded and Fee Sent. */
internal class SwapModelTimingAnalyticsTest : SwapModelTestBase() {

    private val wallet = createHotWallet(walletId = userWalletId)
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(currency = createToken(), wallet = wallet)
    private val provider = swapProvider(id = "1inch", type = ExchangeProviderType.DEX)
    private val events = mutableListOf<AnalyticsEvent>()

    @BeforeEach
    fun setUp() {
        clearMocks(swapInteractor, swapFeatureToggles, swapTransferInteractor)
        setUpBase()
        events.clear()
        every { analyticsEventHandler.send(capture(events)) } returns Unit
        every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns true
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            awaitCancellation()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AmountReady {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN amount entered WHEN fee lands on the selected quote THEN Amount Ready is sent unless the fee sheet is open`(
            model: AmountReadyModel,
        ) = runTest {
            // Arrange
            val swapModel = createAmountEnteredModel()
            val loadedQuote = swapModel.dataState.lastLoadedSwapStates.getValue(provider) as SwapState.QuotesLoadedState
            coEvery { swapInteractor.applySwapFee(loadedQuote, any(), any(), any()) } returns quote()
            if (model.isFeeSheetOpen) swapModel.feeSelectorRepository.choosingInProgress(true)

            // Act
            swapModel.feeSelectorRepository.onResult(feeContent(fee = coinFee()))
            runCurrent()

            // Assert
            val actual = events.filterIsInstance<SwapEvents.AmountReady>().map { it.params - "Duration" }
            assertThat(actual).containsExactlyElementsIn(model.expectedParams)
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            AmountReadyModel(
                name = "GIVEN fee sheet closed THEN sent",
                isFeeSheetOpen = false,
                expectedParams = listOf(
                    mapOf(
                        "Flow" to "Swap",
                        "Provider Type" to "DEX",
                        "Fee Token" to "Coin",
                        "Reduced" to "No",
                        "Requotes" to "0",
                    ),
                ),
            ),
            AmountReadyModel(
                name = "GIVEN fee sheet open THEN held: the fee isn't final",
                isFeeSheetOpen = true,
                expectedParams = emptyList(),
            ),
        )
    }

    data class AmountReadyModel(
        val name: String,
        val isFeeSheetOpen: Boolean,
        val expectedParams: List<Map<String, String>>,
    ) {
        override fun toString() = name
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FeeSent {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN swap sent WHEN the swap data has Express gas THEN Fee Sent compares it with the sent gas`(
            model: FeeSentModel,
        ) = runTest {
            // Arrange
            coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
            coEvery {
                swapInteractor.onSwap(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } returns SwapTransactionState.TxSent(txHash = "tx-hash", txId = "tx-id", timestamp = 0L)
            every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns "".right()
            val swapModel = createLoadedModel(swapData = mockk(relaxed = true) { every { transaction } returns model.tx })
            swapModel.feeSelectorRepository.state.value = feeContent(fee = model.fee)

            // Act
            swapModel.uiState.swapButton.onClick()
            runCurrent()

            // Assert
            assertThat(events.filterIsInstance<SwapEvents.FeeSent>()).containsExactlyElementsIn(model.expected)
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            FeeSentModel(
                name = "GIVEN DEX gas and an EVM fee THEN sent",
                tx = dex(gas = BigInteger.valueOf(200_000)),
                fee = evmFee(gasLimit = 230_000),
                expected = listOf(
                    SwapEvents.FeeSent(
                        providerType = "DEX",
                        providerId = "1inch",
                        network = "ethereum",
                        feeToken = FeeTokenKind.COIN,
                        expressGas = BigInteger.valueOf(200_000),
                        sentGas = BigInteger.valueOf(230_000),
                    ),
                ),
            ),
            FeeSentModel(
                name = "GIVEN DEX without gas THEN not sent",
                tx = dex(gas = null),
                fee = evmFee(gasLimit = 230_000),
                expected = emptyList(),
            ),
            FeeSentModel(
                name = "GIVEN CEX transaction THEN not sent",
                tx = mockk<ExpressTransactionModel.CEX>(relaxed = true),
                fee = evmFee(gasLimit = 230_000),
                expected = emptyList(),
            ),
            FeeSentModel(
                name = "GIVEN non-EVM fee THEN not sent",
                tx = dex(gas = BigInteger.valueOf(200_000)),
                fee = coinFee(),
                expected = emptyList(),
            ),
        )
    }

    data class FeeSentModel(
        val name: String,
        val tx: ExpressTransactionModel,
        val fee: Fee,
        val expected: List<SwapEvents.FeeSent>,
    ) {
        override fun toString() = name
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FeeLoaded {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN amount entered WHEN the fee selector loads the coin fee THEN Fee Loaded reports the result`(
            model: FeeLoadedModel,
        ) = runTest {
            // Arrange
            val swapModel = createAmountEnteredModel()
            swapModel.dataState = swapModel.dataState.copy(
                lastLoadedSwapStates = mapOf(provider to quote(swapData = mockk(relaxed = true))),
            )
            coEvery { swapInteractor.loadSwapFee(any(), any(), any(), any(), any(), any(), any(), any()) } returns
                if (model.isFeeLoaded) loadedSwapFee().right() else GetFeeError.UnknownError.left()
            every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns model.isTrackingEnabled

            // Act
            swapModel.feeSelectorRepository.loadFee()

            // Assert
            val actual = events.filterIsInstance<SwapEvents.FeeLoaded>().map { it.params - "Duration" }
            assertThat(actual).containsExactlyElementsIn(model.expectedParams)
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            FeeLoadedModel(
                name = "GIVEN fee loaded THEN sent as OK",
                isFeeLoaded = true,
                isTrackingEnabled = true,
                expectedParams = listOf(feeLoadedParams(result = "OK")),
            ),
            FeeLoadedModel(
                name = "GIVEN fee failed THEN sent as Error",
                isFeeLoaded = false,
                isTrackingEnabled = true,
                expectedParams = listOf(feeLoadedParams(result = "Error")),
            ),
            FeeLoadedModel(
                name = "GIVEN max fee coverage off THEN not sent",
                isFeeLoaded = true,
                isTrackingEnabled = false,
                expectedParams = emptyList(),
            ),
        )

        private fun feeLoadedParams(result: String) = mapOf(
            "Flow" to "Swap",
            "Provider Type" to "DEX",
            "Fee Token" to "Coin",
            "Result" to result,
        )

        private fun loadedSwapFee(): SwapFee = mockk(relaxed = true) {
            every { transactionFeeResult } returns mockk<TransactionFeeResult.Loaded>(relaxed = true)
        }
    }

    data class FeeLoadedModel(
        val name: String,
        val isFeeLoaded: Boolean,
        val isTrackingEnabled: Boolean,
        val expectedParams: List<Map<String, String>>,
    ) {
        override fun toString() = name
    }

    private fun TestScope.createLoadedModel(swapData: SwapDataModel? = null): SwapModel {
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = toStatus,
            amount = ENTERED,
            selectedProvider = provider,
            selectedPairProviders = listOf(provider),
            lastLoadedSwapStates = mapOf(provider to quote(swapData = swapData)),
        )
        return model
    }

    private fun TestScope.createAmountEnteredModel(): SwapModel {
        val model = createLoadedModel()
        model.actions.onAmountChanged(ENTERED)
        advanceTimeBy(DEBOUNCE_MS + 1)
        runCurrent()
        model.dataState = model.dataState.copy(
            amount = ENTERED,
            selectedProvider = provider,
            lastLoadedSwapStates = mapOf(provider to quote()),
        )
        clearMocks(swapInteractor, answers = false)
        return model
    }

    private fun quote(swapData: SwapDataModel? = null): SwapState.QuotesLoadedState = createQuotesLoadedState(
        provider = provider,
        fromAmount = ENTERED,
        from = fromStatus,
        to = toStatus,
        balanceStatus = SwapBalanceStatus.Sufficient,
        swapDataModel = swapData,
    )

    private fun feeContent(fee: Fee): FeeSelectorUM.Content = mockk(relaxed = true) {
        every { selectedFeeItem } returns FeeItem.Market(fee = fee)
        every { feeExtraInfo.feeCryptoCurrencyStatus } returns
            CryptoCurrencyStatus(currency = createCoin(), value = CryptoCurrencyStatus.Loading)
    }

    private fun dex(gas: BigInteger?): ExpressTransactionModel.DEX = mockk(relaxed = true) {
        every { this@mockk.gas } returns gas
    }

    private fun evmFee(gasLimit: Long) = Fee.Ethereum.EIP1559(
        amount = ethAmount(),
        gasLimit = BigInteger.valueOf(gasLimit),
        maxFeePerGas = BigInteger.ONE,
        priorityFee = BigInteger.ONE,
    )

    private fun coinFee() = Fee.Common(ethAmount())

    private fun ethAmount() = Amount(currencySymbol = "ETH", value = BigDecimal("0.01"), decimals = DECIMALS)

    private companion object {
        const val ENTERED = "1.0"
        const val DECIMALS = 18
        const val DEBOUNCE_MS = 1_000L
    }
}