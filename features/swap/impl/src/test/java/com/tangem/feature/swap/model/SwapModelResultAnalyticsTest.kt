package com.tangem.feature.swap.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.ui.navigationButtons.NavigationUM
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.feature.swap.analytics.SwapEvents
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.ui.FeeBucket
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createNetwork
import com.tangem.feature.swap.mcp.createToken
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

internal class SwapModelResultAnalyticsTest : SwapModelTestBase() {

    private val wallet = createHotWallet(walletId = userWalletId)
    private val polygon = createNetwork(rawId = "polygon-pos", name = "Polygon")
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(currency = createToken(network = polygon), wallet = wallet)
    private val provider = swapProvider(id = "changelly", name = "Changelly", type = ExchangeProviderType.CEX)
    private val events = mutableListOf<AnalyticsEvent>()

    @BeforeEach
    fun setUp() {
        setUpBase()
        events.clear()
        every { analyticsEventHandler.send(capture(events)) } returns Unit
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
        coEvery { appsFlyerRepository.getConversionData() } returns null
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns EXPLORER_URL.right()
    }

    @Test
    fun `GIVEN swap sent WHEN success shown THEN swap in progress sent with pair provider and fee`() = runTest {
        // Arrange
        val model = createSwapReadyModel(txExternalUrl = STATUS_URL)

        // Act
        model.actions.onSwapClick()
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.SwapInProgressScreen>()).containsExactly(
            SwapEvents.SwapInProgressScreen(
                provider = provider,
                commission = FeeBucket.MARKET,
                sendBlockchain = "Ethereum",
                receiveBlockchain = "Polygon",
                sendToken = "ETH",
                receiveToken = "USDT",
                feeToken = "ETH",
                feeAssetType = AnalyticsParam.FeeAssetType.Coin,
                fromDerivationIndex = 0,
                toDerivationIndex = 0,
                referralId = null,
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN swap failed WHEN swap clicked THEN swap in progress not sent`() = runTest {
        // Arrange
        val model = createSwapReadyModel(txExternalUrl = STATUS_URL)
        coEvery {
            swapInteractor.onSwap(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns SwapTransactionState.Error.TransactionError(error = null)

        // Act
        model.actions.onSwapClick()
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.SwapInProgressScreen>()).isEmpty()
        model.onDestroy()
    }

    @Test
    fun `GIVEN swap success shown WHEN explore clicked THEN button explore sent with send token`() = runTest {
        // Arrange
        val model = createSwapReadyModel(txExternalUrl = STATUS_URL)
        model.actions.onSwapClick()
        runCurrent()
        val navigation = requireNotNull(model.uiState.successState).navigationUM as NavigationUM.Content

        // Act
        navigation.primaryButton.onClick()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.ButtonExplore>()).containsExactly(SwapEvents.ButtonExplore("ETH"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN swap success with status url WHEN status clicked THEN button status sent with send token`() = runTest {
        // Arrange
        val model = createSwapReadyModel(txExternalUrl = STATUS_URL)
        model.actions.onSwapClick()
        runCurrent()

        // Act
        requireNotNull(model.uiState.successState).onStatusButtonClick()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.ButtonStatus>()).containsExactly(SwapEvents.ButtonStatus("ETH"))
        model.onDestroy()
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = [" "])
    fun `GIVEN swap success without status url WHEN status clicked THEN button status not sent`(
        txExternalUrl: String?,
    ) = runTest {
        // Arrange
        val model = createSwapReadyModel(txExternalUrl = txExternalUrl)
        model.actions.onSwapClick()
        runCurrent()

        // Act
        requireNotNull(model.uiState.successState).onStatusButtonClick()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.ButtonStatus>()).isEmpty()
        model.onDestroy()
    }

    @Test
    fun `GIVEN transfer sent WHEN success shown THEN transfer in progress sent with pair and fee network`() = runTest {
        // Arrange
        val model = createTransferReadyModel()
        coEvery { swapTransferInteractor.sendTransfer(any(), any(), any(), any(), any()) } returns "tx-hash".right()

        // Act
        model.actions.onTransferClick()
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.TransferInProgressScreen>()).containsExactly(
            SwapEvents.TransferInProgressScreen(
                fromCurrency = fromStatus.currency,
                toCurrency = toStatus.currency,
                feeNetwork = createNetwork(),
                isTangemPay = false,
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN transfer failed WHEN result handled THEN transfer in progress not sent`() = runTest {
        // Arrange
        val model = createTransferReadyModel()
        coEvery { swapTransferInteractor.sendTransfer(any(), any(), any(), any(), any()) } returns
            SendTransactionError.DataError(message = "rejected").left()

        // Act
        model.actions.onTransferClick()
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.TransferInProgressScreen>()).isEmpty()
        model.onDestroy()
    }

    private fun TestScope.createSwapReadyModel(txExternalUrl: String?): SwapModel {
        coEvery {
            swapInteractor.onSwap(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns SwapTransactionState.TxSent(
            txHash = "tx-hash",
            txId = "tx-id",
            txExternalUrl = txExternalUrl,
            timestamp = 0L,
        )
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = toStatus,
            amount = AMOUNT,
            selectedProvider = provider,
            selectedPairProviders = listOf(provider),
            lastLoadedSwapStates = mapOf(
                provider to createQuotesLoadedState(
                    provider = provider,
                    fromAmount = AMOUNT,
                    from = fromStatus,
                    to = toStatus,
                    balanceStatus = SwapBalanceStatus.Sufficient,
                ),
            ),
        )
        model.feeSelectorRepository.state.value = feeContent()
        return model
    }

    private fun TestScope.createTransferReadyModel(): SwapModel {
        every { swapTransferStateBuilder.createTransferInProgressState(any()) } answers { firstArg() }
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = toStatus,
            amount = AMOUNT,
            currentTransferState = mockk<SwapState.Transfer>(relaxed = true) {
                every { sendingAmount } returns BigDecimal(AMOUNT)
            },
        )
        model.feeSelectorRepository.state.value = feeContent()
        return model
    }

    private fun feeContent(): FeeSelectorUM.Content = mockk(relaxed = true) {
        every { selectedFeeItem } returns FeeItem.Market(
            fee = Fee.Common(Amount(currencySymbol = "ETH", value = BigDecimal("0.01"), decimals = DECIMALS)),
        )
        every { feeExtraInfo.feeCryptoCurrencyStatus } returns
            CryptoCurrencyStatus(currency = createCoin(), value = CryptoCurrencyStatus.Loading)
    }

    private companion object {
        const val AMOUNT = "1.0"
        const val DECIMALS = 18
        const val EXPLORER_URL = "https://explorer.example/tx/tx-hash"
        const val STATUS_URL = "https://changelly.example/status/tx-hash"
    }
}