package com.tangem.feature.swap.model

import arrow.core.Either
import arrow.core.right
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.ui.SwapTransactionState
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createNetwork
import com.tangem.feature.swap.mcp.createToken
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class SwapModelSwapExecutedHistoryTest : SwapModelTestBase() {

    private val wallet = createHotWallet(walletId = userWalletId)
    private val polygon = createNetwork(rawId = "polygon-pos", name = "Polygon")
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(currency = createToken(network = polygon), wallet = wallet)

    @BeforeEach
    fun setUp() {
        setUpBase()
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
        coEvery { appsFlyerRepository.getConversionData() } returns null
        every { getExplorerTransactionUrlUseCase(txHash = any(), currency = any()) } returns "".right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN swap sent WHEN success shown THEN history is asked for the sent deal`(model: QuotedSwapModel) =
        runTest {
            // Arrange
            val swapModel = createSwapReadyModel(model)
            stubSwapResult(SwapTransactionState.TxSent(txHash = "tx-hash", txId = SENT_DEAL_ID, timestamp = 0L))

            // Act
            swapModel.actions.onSwapClick()
            runCurrent()

            // Assert
            verify(exactly = 1) {
                appTxHistoryFetcher.invoke(
                    TxHistoryFetchTrigger.OnExpressOperationExecute(
                        walletId = userWalletId,
                        type = TxHistoryFetchTrigger.OnExpressOperationExecute.Swap,
                        txId = SENT_DEAL_ID,
                    ),
                )
            }
            swapModel.onDestroy()
        }

    @Test
    fun `GIVEN swap failed WHEN swap clicked THEN history is not asked`() = runTest {
        // Arrange
        val swapModel = createSwapReadyModel(
            QuotedSwapModel(providerType = ExchangeProviderType.CEX, quotedSwapData = null),
        )
        stubSwapResult(SwapTransactionState.Error.TransactionError(error = null))

        // Act
        swapModel.actions.onSwapClick()
        runCurrent()

        // Assert
        verify(exactly = 0) { appTxHistoryFetcher.invoke(any()) }
        swapModel.onDestroy()
    }

    private fun stubSwapResult(result: SwapTransactionState) {
        coEvery {
            swapInteractor.onSwap(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns result
    }

    private fun TestScope.createSwapReadyModel(quoted: QuotedSwapModel): SwapModel {
        val provider = swapProvider(id = "provider", name = "Provider", type = quoted.providerType)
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
                    swapDataModel = quoted.quotedSwapData,
                ),
            ),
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

    data class QuotedSwapModel(val providerType: ExchangeProviderType, val quotedSwapData: SwapDataModel?)

    companion object {
        private const val AMOUNT = "1.0"
        private const val DECIMALS = 18
        private const val SENT_DEAL_ID = "sent-deal-id"

        @JvmStatic
        fun provideTestModels() = listOf(
            // A CEX quote carries no deal: it is created only when the swap is confirmed
            QuotedSwapModel(providerType = ExchangeProviderType.CEX, quotedSwapData = null),
            // A DEX quote that came back as a plain send is re-requested at confirm, which creates another deal
            QuotedSwapModel(providerType = ExchangeProviderType.DEX, quotedSwapData = quotedSendData()),
        )

        private fun quotedSendData() = SwapDataModel(
            toTokenAmount = SwapAmount(BigDecimal.ONE, DECIMALS),
            transaction = ExpressTransactionModel.CEX(
                fromAmount = SwapAmount(BigDecimal.ONE, DECIMALS),
                toAmount = SwapAmount(BigDecimal.ONE, DECIMALS),
                txValue = null,
                txId = "quoted-deal-id",
                txTo = "0xpayin",
                txExtraId = null,
                externalTxId = "external",
                externalTxUrl = "",
                txExtraIdName = null,
            ),
        )
    }
}