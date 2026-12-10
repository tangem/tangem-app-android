package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.express.models.ExpressError
import com.tangem.feature.swap.analytics.SwapEvents
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.createTokenSwapInfo
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.mcp.createNetwork
import com.tangem.feature.swap.mcp.createToken
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class SwapModelNoticeAnalyticsTest : SwapModelTestBase() {

    private val wallet = createHotWallet(walletId = userWalletId)
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(
        currency = createToken(network = createNetwork(rawId = "polygon-pos", name = "Polygon")),
        wallet = wallet,
    )
    private val provider = swapProvider(
        id = "1inch",
        name = "1inch",
        slippage = BigDecimal("1"),
        isCustomSlippageSupported = true,
    )
    private val events = mutableListOf<AnalyticsEvent>()

    @BeforeEach
    fun setUp() {
        clearMocks(
            analyticsEventHandler,
            analyticsErrorEventHandler,
            swapInteractor,
            swapTransferInteractor,
            swapTransferStateBuilder,
            initialCurrenciesResolver,
        )
        setUpBase()
        events.clear()
        every { analyticsEventHandler.send(capture(events)) } returns Unit
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PriceImpactNotices {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN quote price impact WHEN quote shown THEN the matching price impact notice is sent`(
            model: PriceImpactModel,
        ) = runTest {
            // Arrange
            val swapModel = createPairModel(quote().copy(priceImpact = model.priceImpact))

            // Act
            swapModel.actions.onProviderSelect(provider.providerId)
            runCurrent()

            // Assert
            val actual = events.filter { it is SwapEvents.HighPriceImpact || it is SwapEvents.TradeTooLarge }
            assertThat(actual).containsExactlyElementsIn(model.expected)
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            PriceImpactModel(
                name = "GIVEN moderate impact THEN high price impact",
                priceImpact = PriceImpact(
                    value = BigDecimal("0.2"),
                    amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                    type = PriceImpact.Type.MEDIUM,
                ),
                expected = listOf(
                    SwapEvents.HighPriceImpact(
                        sendToken = "ETH",
                        receiveToken = "USDT",
                        sendBlockchain = "Ethereum",
                        receiveBlockchain = "Polygon",
                        providerName = "1inch",
                    ),
                ),
            ),
            PriceImpactModel(
                name = "GIVEN severe impact THEN trade too large",
                priceImpact = PriceImpact(
                    value = BigDecimal("0.6"),
                    amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                    type = PriceImpact.Type.HIGH,
                ),
                expected = listOf(
                    SwapEvents.TradeTooLarge(
                        sendToken = "ETH",
                        receiveToken = "USDT",
                        sendBlockchain = "Ethereum",
                        receiveBlockchain = "Polygon",
                        providerName = "1inch",
                    ),
                ),
            ),
            PriceImpactModel(
                name = "GIVEN no impact THEN nothing sent",
                priceImpact = PriceImpact.Empty,
                expected = emptyList(),
            ),
        )
    }

    data class PriceImpactModel(val name: String, val priceImpact: PriceImpact, val expected: List<AnalyticsEvent>) {
        override fun toString() = name
    }

    @Test
    fun `GIVEN permission required WHEN quote shown twice for the same pair THEN permission needed sent once`() =
        runTest {
            // Arrange
            val permission = PermissionDataState.PermissionRequired(isResetApproval = false, spenderAddress = "0xSpender")
            val swapModel = createPairModel(quote().copy(permissionState = permission))

            // Act
            swapModel.actions.onProviderSelect(provider.providerId)
            runCurrent()
            swapModel.actions.onProviderSelect(provider.providerId)
            runCurrent()

            // Assert
            assertThat(events.filterIsInstance<SwapEvents.NoticePermissionNeeded>()).containsExactly(
                SwapEvents.NoticePermissionNeeded(sendToken = "ETH", receiveToken = "USDT", provider = provider),
            )
            swapModel.onDestroy()
        }

    @Test
    fun `GIVEN no permission required WHEN quote shown THEN permission needed not sent`() = runTest {
        // Arrange
        val swapModel = createPairModel(quote())

        // Act
        swapModel.actions.onProviderSelect(provider.providerId)
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.NoticePermissionNeeded>()).isEmpty()
        swapModel.onDestroy()
    }

    @Test
    fun `GIVEN custom slippage below half the default WHEN quote shown THEN custom slippage threshold sent`() =
        runTest {
            // Arrange
            val swapModel = createPairModel(quote())
            swapModel.dataState = swapModel.dataState.copy(
                slippage = SwapSlippageState.Custom(value = BigDecimal("0.1"), quoteKey = null),
            )

            // Act
            swapModel.actions.onProviderSelect(provider.providerId)
            runCurrent()

            // Assert
            assertThat(events.filterIsInstance<SwapEvents.NoticeCustomSlippageThreshold>()).containsExactly(
                SwapEvents.NoticeCustomSlippageThreshold(
                    fromCurrency = fromStatus.currency,
                    toCurrency = toStatus.currency,
                    slippage = BigDecimal("0.1"),
                ),
            )
            swapModel.onDestroy()
        }

    @Test
    fun `GIVEN default slippage WHEN quote shown THEN custom slippage threshold not sent`() = runTest {
        // Arrange
        val swapModel = createPairModel(quote())

        // Act
        swapModel.actions.onProviderSelect(provider.providerId)
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.NoticeCustomSlippageThreshold>()).isEmpty()
        swapModel.onDestroy()
    }

    @Test
    fun `GIVEN provider quote failed WHEN provider shown THEN express error sent through the error handler`() =
        runTest {
            // Arrange
            val error = SwapState.SwapError(
                fromTokenInfo = createTokenSwapInfo(status = fromStatus),
                error = ExpressDataError.ExchangeNotPossibleError(code = EXCHANGE_NOT_POSSIBLE_CODE),
                balanceStatus = SwapBalanceStatus.Sufficient,
            )
            val swapModel = createPairModel(error)

            // Act
            swapModel.actions.onProviderSelect(provider.providerId)
            runCurrent()

            // Assert
            val expected = SwapEvents.NoticeProviderError(
                sendToken = "ethereum:ETH",
                receiveToken = "polygon-pos:USDT",
                provider = provider,
                errorCode = EXCHANGE_NOT_POSSIBLE_CODE,
                errorMessage = null,
            )
            verify(exactly = 1) { analyticsErrorEventHandler.sendErrorEvent(expected) }
            assertThat(events.filterIsInstance<SwapEvents.NoticeProviderError>()).isEmpty()
            swapModel.onDestroy()
        }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ChangellyPromo {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN providers quoted for the first time WHEN one is recommended THEN Changelly promo state follows the best rate`(
            model: ChangellyModel,
        ) = runTest {
            // Arrange
            coEvery { swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any()) } returns
                mapOf(
                    model.recommended to ratedQuote(model.recommended, toAmountFiat = model.recommendedToFiat),
                    model.other to ratedQuote(model.other, toAmountFiat = model.otherToFiat),
                )
            val swapModel = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            runCurrent()
            swapModel.dataState = swapModel.dataState.copy(
                fromSwapCurrencyStatus = fromStatus,
                toSwapCurrencyStatus = toStatus,
                amount = "1.0",
                selectedPairProviders = listOf(model.recommended, model.other),
            )

            // Act
            swapModel.onStart()
            runCurrent()

            // Assert
            assertThat(events.filterIsInstance<SwapEvents.ChangellyActivity>()).containsExactlyElementsIn(model.expected)
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            ChangellyModel(
                name = "GIVEN Changelly recommended and best THEN Native",
                recommended = cexProvider(id = "changelly", isRecommended = true),
                other = cexProvider(id = "simpleswap", isRecommended = false),
                recommendedToFiat = "99",
                otherToFiat = "90",
                expected = listOf(SwapEvents.ChangellyActivity(SwapEvents.ChangellyActivity.PromoState.Native)),
            ),
            ChangellyModel(
                name = "GIVEN Changelly recommended but another is best THEN Recommended",
                recommended = cexProvider(id = "changelly", isRecommended = true),
                other = cexProvider(id = "simpleswap", isRecommended = false),
                recommendedToFiat = "90",
                otherToFiat = "99",
                expected = listOf(SwapEvents.ChangellyActivity(SwapEvents.ChangellyActivity.PromoState.Recommended)),
            ),
            ChangellyModel(
                name = "GIVEN another provider recommended THEN nothing sent",
                recommended = cexProvider(id = "simpleswap", isRecommended = true),
                other = cexProvider(id = "changelly", isRecommended = false),
                recommendedToFiat = "99",
                otherToFiat = "90",
                expected = emptyList(),
            ),
        )
    }

    data class ChangellyModel(
        val name: String,
        val recommended: SwapProvider,
        val other: SwapProvider,
        val recommendedToFiat: String,
        val otherToFiat: String,
        val expected: List<AnalyticsEvent>,
    ) {
        override fun toString() = name
    }

    @Test
    fun `GIVEN transfer pair WHEN pair initialised THEN transfer mode switched sent with the pair`() = runTest {
        // Arrange
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
        stubTransferUpdate()

        // Act
        val swapModel = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.TransferModeSwitched>()).containsExactly(
            SwapEvents.TransferModeSwitched(fromCurrency = fromStatus.currency, toCurrency = toStatus.currency),
        )
        swapModel.onDestroy()
    }

    @Test
    fun `GIVEN swap pair WHEN pair initialised THEN transfer mode switched not sent`() = runTest {
        // Act
        val swapModel = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()

        // Assert
        assertThat(events.filterIsInstance<SwapEvents.TransferModeSwitched>()).isEmpty()
        swapModel.onDestroy()
    }

    private fun TestScope.createPairModel(state: SwapState): SwapModel {
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = toStatus,
            amount = "1.0",
            selectedPairProviders = listOf(provider),
            lastLoadedSwapStates = mapOf(provider to state),
        )
        return model
    }

    private fun stubTransferUpdate() {
        coEvery {
            swapTransferInteractor.updateTransfer(
                fromSwapCurrencyStatus = any(),
                toSwapCurrencyStatus = any(),
                fromTokenAmount = any(),
                feePaidCurrencyStatus = any(),
                fee = any(),
            )
        } returns SwapState.EmptyAmountState(zeroAmountEquivalent = TextReference.EMPTY, isTransferMode = true)
        every { swapTransferStateBuilder.updateTransferTitle(any()) } answers { firstArg() }
    }

    private fun quote(): SwapState.QuotesLoadedState =
        createQuotesLoadedState(provider = provider, from = fromStatus, to = toStatus)

    private fun ratedQuote(provider: SwapProvider, toAmountFiat: String): SwapState.QuotesLoadedState {
        val quote = createQuotesLoadedState(provider = provider, from = fromStatus, to = toStatus)
        return quote.copy(
            fromTokenInfo = quote.fromTokenInfo.copy(amountFiat = BigDecimal("100")),
            toTokenInfo = quote.toTokenInfo.copy(amountFiat = BigDecimal(toAmountFiat)),
        )
    }

    private fun cexProvider(id: String, isRecommended: Boolean) = SwapProvider(
        providerId = id,
        name = id,
        type = ExchangeProviderType.CEX,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        isRecommended = isRecommended,
        slippage = null,
    )

    private companion object {
        const val EXCHANGE_NOT_POSSIBLE_CODE = 2250
    }
}