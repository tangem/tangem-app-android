package com.tangem.features.swap.v2.impl.notifications.model

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.ExpressProviderType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.domain.swap.models.SwapAmountType
import com.tangem.features.swap.v2.impl.SendWithSwapFeatureToggles
import com.tangem.features.swap.v2.impl.amount.entity.PriceImpact
import com.tangem.features.swap.v2.impl.common.entity.SwapQuoteUM
import com.tangem.features.swap.v2.impl.notifications.DefaultSwapNotificationsUpdateTrigger
import com.tangem.features.swap.v2.impl.notifications.SwapNotificationsComponent
import com.tangem.features.swap.v2.impl.notifications.SwapNotificationsComponent.Params.SwapNotificationData
import com.tangem.features.swap.v2.impl.notifications.SwapNotificationsUpdateListener
import com.tangem.features.swap.v2.impl.notifications.entity.SwapNotificationUM
import com.tangem.features.swap.v2.impl.sendviaswap.analytics.SendWithSwapAnalyticEvents
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

/**
 * Covers the swap-v2 half of the region-restriction gate: a restricted quote reaches this model as a
 * successful [SwapQuoteUM.Content] carrying `isRestricted = true` (never as an [ExpressError]), and it
 * must become a blocking [SwapNotificationUM.Error.RegionRestriction] so `hasErrorFlow` disables Send.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapNotificationsModelTest {

    private val notificationDataFlow = MutableSharedFlow<SwapNotificationData>(extraBufferCapacity = 8)
    private val updateListener: SwapNotificationsUpdateListener = mockk {
        every { updateTriggerFlow } returns notificationDataFlow
    }
    private val updateTrigger: DefaultSwapNotificationsUpdateTrigger = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val featureToggles: SendWithSwapFeatureToggles = mockk()

    private val currencyFactory = MockCryptoCurrencyFactory()
    private val fromCurrency = currencyFactory.createCoin(Blockchain.Ethereum)
    private val toCurrency = currencyFactory.createCoin(Blockchain.Bitcoin)

    private val sentEvents = mutableListOf<AnalyticsEvent>()

    @BeforeEach
    fun resetMocks() {
        clearMocks(updateTrigger, analyticsEventHandler, featureToggles)
        sentEvents.clear()
        every { analyticsEventHandler.send(capture(sentEvents)) } just Runs
        every { featureToggles.isSwapLiquidityImpactEnabled } returns false
    }

    @Test
    fun `GIVEN restricted quote WHEN model created THEN region restriction notification shown`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = contentQuote(isRestricted = true))

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).containsExactly(SwapNotificationUM.Error.RegionRestriction)
        coVerify { updateTrigger.callbackHasError(true) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN empty quote WHEN model created THEN unsupported pair notification shown and error reported`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = SwapQuoteUM.Empty)

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).containsExactly(SwapNotificationUM.Warning.UnsupportedPair)
        coVerify { updateTrigger.callbackHasError(true) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN purchasable quote WHEN model created THEN no notifications and no error reported`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = contentQuote(isRestricted = false))

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isEmpty()
        coVerify { updateTrigger.callbackHasError(false) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no quote WHEN model created THEN no notifications and no error reported`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = null)

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isEmpty()
        coVerify { updateTrigger.callbackHasError(false) }
        model.onDestroy()
    }

    /**
     * Documents a guard-ordering hazard rather than a desired behaviour: `addExpressErrorNotification`
     * bails out unless BOTH currencies are known, and SendWithSwapConfirmModel supplies them from
     * nullable fields. When one is missing the express error is dropped, `hasError` stays false, and
     * nothing disables Send. If that is ever deemed unacceptable, this test is the one to flip.
     *
     * The restriction path is deliberately not subject to this guard — `maybeAddRegionRestrictionError`
     * reads only the quote, so it survives an unknown receive currency.
     */
    @Test
    fun `GIVEN express error and unknown receive currency WHEN model created THEN notification dropped`() = runTest {
        // Arrange
        val model = createModel(
            testScope = this,
            quote = SwapQuoteUM.Error(
                provider = provider,
                expressError = ExpressError.AmountError.TooSmallError(code = 1, amount = BigDecimal.ONE),
            ),
            toCryptoCurrency = null,
        )

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isEmpty()
        coVerify { updateTrigger.callbackHasError(false) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN restricted quote WHEN model created THEN geo restriction analytics sent`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = contentQuote(isRestricted = true))

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(sentEvents).containsExactly(geoRestrictionEvent(direction = "From"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN receive amount entered WHEN restriction shown THEN direction reported as To`() = runTest {
        // Arrange
        val model = createModel(
            testScope = this,
            quote = contentQuote(isRestricted = true),
            amountType = SwapAmountType.To,
        )

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(sentEvents).containsExactly(geoRestrictionEvent(direction = "To"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN purchasable quote WHEN model created THEN no geo restriction analytics sent`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = contentQuote(isRestricted = false))

        // Act
        advanceUntilIdle()

        // Assert
        assertThat(sentEvents).isEmpty()
        model.onDestroy()
    }

    @Test
    fun `GIVEN restriction reported WHEN quote polled again THEN analytics not repeated`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = contentQuote(isRestricted = true))
        advanceUntilIdle()

        // Act
        notificationDataFlow.emit(notificationData(quote = contentQuote(isRestricted = true)))
        advanceUntilIdle()

        // Assert
        assertThat(sentEvents).containsExactly(geoRestrictionEvent(direction = "From"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN restriction cleared WHEN it appears again THEN analytics sent again`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = contentQuote(isRestricted = true))
        advanceUntilIdle()

        // Act
        notificationDataFlow.emit(notificationData(quote = contentQuote(isRestricted = false)))
        advanceUntilIdle()
        notificationDataFlow.emit(notificationData(quote = contentQuote(isRestricted = true)))
        advanceUntilIdle()

        // Assert
        val event = geoRestrictionEvent(direction = "From")
        assertThat(sentEvents).containsExactly(event, event)
        model.onDestroy()
    }

    @Test
    fun `GIVEN restriction event sent WHEN inspected THEN it carries the agreed params`() = runTest {
        // Arrange
        val model = createModel(testScope = this, quote = contentQuote(isRestricted = true))

        // Act
        advanceUntilIdle()

        // Assert
        val event = sentEvents.single()
        assertThat(event.id).isEqualTo("[Token / Send] Notice - Geo Restriction")
        assertThat(event.params).containsExactlyEntriesIn(
            mapOf(
                "Direction" to "From",
                "Send Token" to fromCurrency.symbol,
                "Receive Token" to toCurrency.symbol,
                "Send Blockchain" to fromCurrency.network.name,
                "Receive Blockchain" to toCurrency.network.name,
            ),
        )
        model.onDestroy()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PriceImpactNotification {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN price impact WHEN model created THEN warning variant shown and its analytics sent`(
            model: PriceImpactModel,
        ) = runTest {
            // Arrange
            every { featureToggles.isSwapLiquidityImpactEnabled } returns model.isLiquidityWording
            val swapModel = createModel(
                testScope = this,
                quote = contentQuote(isRestricted = false),
                priceImpact = PriceImpact(
                    value = TextReference.EMPTY,
                    amountSignificance = model.amountSignificance,
                    type = model.type,
                ),
            )

            // Act
            advanceUntilIdle()

            // Assert
            assertThat(swapModel.uiState.value).containsExactly(model.expectedNotification)
            val event = sentEvents.single()
            assertThat(event.id).isEqualTo(model.expectedEventId)
            assertThat(event.params).isEqualTo(
                mapOf(
                    "Send Token" to fromCurrency.symbol,
                    "Receive Token" to toCurrency.symbol,
                    "Send Blockchain" to fromCurrency.network.name,
                    "Receive Blockchain" to toCurrency.network.name,
                    "Provider" to provider.name,
                ),
            )
            coVerify { updateTrigger.callbackHasError(false) }
            swapModel.onDestroy()
        }

        @Test
        fun `GIVEN price impact up to 10 percent WHEN model created THEN no warning and no analytics`() = runTest {
            // Arrange
            every { featureToggles.isSwapLiquidityImpactEnabled } returns true
            val swapModel = createModel(
                testScope = this,
                quote = contentQuote(isRestricted = false),
                priceImpact = PriceImpact(
                    value = TextReference.EMPTY,
                    amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                    type = PriceImpact.Type.LOW,
                ),
            )

            // Act
            advanceUntilIdle()

            // Assert
            assertThat(swapModel.uiState.value).isEmpty()
            assertThat(sentEvents).isEmpty()
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            PriceImpactModel(
                type = PriceImpact.Type.MEDIUM,
                amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                isLiquidityWording = false,
                expectedNotification = SwapNotificationUM.Warning.HighPriceImpact(
                    PriceImpactWarning.Moderate.HIGH_PRICE_IMPACT,
                ),
                expectedEventId = "[Token / Send] Notice - High price impact",
            ),
            PriceImpactModel(
                type = PriceImpact.Type.HIGH,
                amountSignificance = PriceImpact.AmountSignificance.HIGH,
                isLiquidityWording = false,
                expectedNotification = SwapNotificationUM.Warning.TradeTooHigh(
                    PriceImpactWarning.Severe.TRADE_TOO_LARGE,
                ),
                expectedEventId = "[Token / Send] Notice - Trade too large",
            ),
            PriceImpactModel(
                type = PriceImpact.Type.MEDIUM,
                amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.HighPriceImpact(
                    PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT,
                ),
                expectedEventId = "[Token / Send] Notice - High price impact",
            ),
            PriceImpactModel(
                type = PriceImpact.Type.MEDIUM,
                amountSignificance = PriceImpact.AmountSignificance.HIGH,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.HighPriceImpact(
                    PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_HIGH_AMOUNT,
                ),
                expectedEventId = "[Token / Send] Notice - High price impact",
            ),
            PriceImpactModel(
                type = PriceImpact.Type.HIGH,
                amountSignificance = PriceImpact.AmountSignificance.MEDIUM,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.TradeTooHigh(
                    PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED,
                ),
                expectedEventId = "[Token / Send] Notice - Trade too large",
            ),
            PriceImpactModel(
                type = PriceImpact.Type.HIGH,
                amountSignificance = PriceImpact.AmountSignificance.HIGH,
                isLiquidityWording = true,
                expectedNotification = SwapNotificationUM.Warning.TradeTooHigh(
                    PriceImpactWarning.Severe.TRADE_TOO_LARGE,
                ),
                expectedEventId = "[Token / Send] Notice - Trade too large",
            ),
        )
    }

    data class PriceImpactModel(
        val type: PriceImpact.Type,
        val amountSignificance: PriceImpact.AmountSignificance,
        val isLiquidityWording: Boolean,
        val expectedNotification: NotificationUM,
        val expectedEventId: String,
    )

    private fun notificationData(
        quote: SwapQuoteUM?,
        toCryptoCurrency: CryptoCurrency? = toCurrency,
        amountType: SwapAmountType? = null,
        priceImpact: PriceImpact? = null,
    ) = SwapNotificationData(
        quote = quote,
        fromCryptoCurrency = fromCurrency,
        // Empty address keeps the memo notification out of the way
        destinationAddress = "",
        toCryptoCurrencyStatus = toCryptoCurrency?.let {
            CryptoCurrencyStatus(currency = it, value = mockk(relaxed = true))
        },
        amountType = amountType,
        priceImpact = priceImpact,
    )

    private fun geoRestrictionEvent(direction: String) = SendWithSwapAnalyticEvents.NoticeGeoRestriction(
        direction = direction,
        sendToken = fromCurrency.symbol,
        receiveToken = toCurrency.symbol,
        sendBlockchain = fromCurrency.network.name,
        receiveBlockchain = toCurrency.network.name,
    )

    private fun createModel(
        testScope: TestScope,
        quote: SwapQuoteUM?,
        toCryptoCurrency: CryptoCurrency? = toCurrency,
        amountType: SwapAmountType? = null,
        priceImpact: PriceImpact? = null,
    ): SwapNotificationsModel {
        val params = SwapNotificationsComponent.Params(
            swapNotificationData = notificationData(
                quote = quote,
                toCryptoCurrency = toCryptoCurrency,
                amountType = amountType,
                priceImpact = priceImpact,
            ),
        )
        return SwapNotificationsModel(
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            swapNotificationsUpdateListener = updateListener,
            swapNotificationsUpdateTrigger = updateTrigger,
            swapAmountUpdateTrigger = mockk(relaxed = true),
            isMemoRequiredUseCase = mockk(relaxed = true),
            analyticsEventHandler = analyticsEventHandler,
            sendWithSwapFeatureToggles = featureToggles,
            paramsContainer = MutableParamsContainer(value = params),
        )
    }

    private fun contentQuote(isRestricted: Boolean): SwapQuoteUM.Content = SwapQuoteUM.Content(
        provider = provider,
        toAmount = BigDecimal.ONE,
        fromAmount = BigDecimal.ONE,
        toAmountValue = TextReference.EMPTY,
        fromAmountValue = TextReference.EMPTY,
        diffPercent = SwapQuoteUM.Content.DifferencePercent.Empty,
        isSingleProvider = false,
        rate = TextReference.EMPTY,
        quoteId = null,
        isRestricted = isRestricted,
    )

    private companion object {
        val provider = ExpressProvider(
            providerId = "p1",
            name = "Test Provider",
            type = ExpressProviderType.CEX,
            imageLarge = "",
            termsOfUse = null,
            privacyPolicy = null,
            slippage = null,
        )
    }
}