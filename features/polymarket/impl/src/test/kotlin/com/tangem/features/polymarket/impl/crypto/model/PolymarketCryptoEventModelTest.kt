package com.tangem.features.polymarket.impl.crypto.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceFeed
import com.tangem.domain.polymarket.model.PolymarketCryptoPricePoint
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceSeries
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCryptoPricesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketHeldPositionsUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.createPredictionRegionAccess
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.crypto.PolymarketCryptoEventComponent
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoEventUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoOutcomeUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM.Action
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderConfig
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketCryptoEventModelTest {

    private val getEvent: GetPolymarketEventUseCase = mockk()
    private val priceFlow = MutableStateFlow(PolymarketCryptoPriceSeries())
    private val observePrices: ObservePolymarketCryptoPricesUseCase = mockk {
        every { this@mockk(any(), any()) } returns priceFlow
    }
    private val quoteFlow = MutableStateFlow(emptyMap<String, PolymarketLiveQuote>())
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase = mockk {
        every { this@mockk(any()) } returns quoteFlow
    }
    private val heldFlow = MutableStateFlow(PolymarketHeldPositions())
    private val observeHeld: ObservePolymarketHeldPositionsUseCase = mockk {
        every { this@mockk(WALLET, any()) } returns heldFlow
    }
    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val isBalanceHidden = MutableStateFlow(false)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk {
        every { isBalanceHidden() } returns isBalanceHidden
    }
    private val models = mutableListOf<PolymarketCryptoEventModel>()
    private val quickOrders = mutableMapOf<PolymarketCryptoEventModel, FakeSlotHost<PolymarketQuickOrderConfig>>()

    private val clockFormat = object : PolymarketCryptoClockFormat {
        override fun clock(atMillis: Long, nowMillis: Long) = "at $atMillis"
        override fun day(atMillis: Long) = "day $atMillis"
        override fun seconds(atMillis: Long) = "seconds $atMillis"
    }

    @Test
    fun `GIVEN Up or Down event WHEN the model is created THEN the event is on screen`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1, title = "Bitcoin Up or Down").right()

        // Act
        val model = createModel(this)
        runCurrent()

        // Assert
        val content = model.uiState.value as PolymarketCryptoEventUM.Content
        assertThat(content.title to content.categoryLabel).isEqualTo(
            stringReference("Bitcoin Up or Down") to stringReference("Crypto"),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN the event cannot be read WHEN retry is tapped THEN the error gives way to the event`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns PolymarketEventError.Network.left()
        val model = createModel(this)
        advanceTimeBy(RETRY_DELAY_MILLIS)
        runCurrent()
        val failed = model.uiState.value
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()

        // Act
        model.onRetryClick()
        runCurrent()

        // Assert
        assertThat(failed).isEqualTo(PolymarketCryptoEventUM.Error)
        assertThat(model.uiState.value).isInstanceOf(PolymarketCryptoEventUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN the event is not Up or Down WHEN the screen is in front THEN the ordinary screen takes its route`() =
        runTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns createPolymarketEvent(id = "w1").right()
            val transform = slot<(List<Route>) -> List<Route>>()
            every { router.navigate(capture(transform), any()) } returns Unit
            val model = createModel(this)
            runCurrent()
            val route = PolymarketRoute.EventDetails("w1", WALLET, categoryLabel = "Crypto", isCryptoUpDown = true)
            val order = PolymarketRoute.PlacePrediction(WALLET, "w1", "market", "asset")

            // Act
            verify(exactly = 0) { router.navigate(any(), any()) }
            model.onResume()
            runCurrent()

            // Assert
            assertThat(transform.captured(listOf(route))).containsExactly(
                route.copy(isAnalyticsOpenedReported = true, isCryptoUpDown = false),
            )
            assertThat(transform.captured(listOf(route, order))).containsExactly(route, order).inOrder()
            assertThat(model.uiState.value).isEqualTo(PolymarketCryptoEventUM.Loading)
            model.onDestroy()
        }

    @Test
    fun `GIVEN the screen in front before the answer WHEN the event proves not Up or Down THEN it is handed over`() =
        runTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } coAnswers {
                delay(ANSWER_DELAY_MILLIS)
                createPolymarketEvent(id = "w1").right()
            }
            val transform = slot<(List<Route>) -> List<Route>>()
            every { router.navigate(capture(transform), any()) } returns Unit
            val model = createModel(this)
            val route = PolymarketRoute.EventDetails("w1", WALLET, isCryptoUpDown = true)

            // Act
            model.onResume()
            runCurrent()
            verify(exactly = 0) { router.navigate(any(), any()) }
            advanceTimeBy(ANSWER_DELAY_MILLIS)
            runCurrent()

            // Assert
            assertThat(transform.captured(listOf(route))).containsExactly(
                route.copy(isAnalyticsOpenedReported = true, isCryptoUpDown = false),
            )
            model.onDestroy()
        }

    @ParameterizedTest
    @CsvSource("1,up-2", "2,up-1")
    fun `GIVEN buttons drawn earlier WHEN one is tapped after its window ended or left THEN no menu opens`(
        loadedInWindow: Int,
        tappedAssetId: String,
    ) = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val model = createModel(this, startMillis = duringCryptoWindow(loadedInWindow))
        runCurrent()

        // Act
        model.onOutcomeClick(assetId = tappedAssetId)

        // Assert
        assertThat(model.outcomes().mapNotNull(PolymarketCryptoOutcomeUM::quickBet)).isEmpty()
        assertThat(model.quickOrder()).isNull()
    }

    @Test
    fun `GIVEN an outcome that can be bought WHEN it is tapped THEN its menu offers the stakes and its button is off`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
            val model = createModel(this)
            runCurrent()

            // Act
            model.onOutcomeClick(assetId = "down-1")

            // Assert
            val (up, down) = model.outcomes()
            assertThat(up.quickBet).isNull()
            assertThat(up.isEnabled to down.isEnabled).isEqualTo(true to false)
            assertThat(down.quickBet?.map { it.action }).containsExactly(
                Action.Buy(amount = BigDecimal(20)),
                Action.Buy(amount = BigDecimal(100)),
                Action.Buy(amount = BigDecimal(500)),
                Action.Buy(amount = BigDecimal(1_000)),
                Action.Buy(amount = null),
            ).inOrder()
            assertThat(model.quickOrder()).isNull()
        }

    @Test
    fun `GIVEN an open menu WHEN it is dismissed THEN it is gone and nothing opens`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val model = createModel(this)
        runCurrent()
        model.onOutcomeClick(assetId = "up-1")

        // Act
        model.onQuickBetDismiss()
        model.onQuickBetClick("up-1", Action.Buy(amount = BigDecimal(20)))

        // Assert
        assertThat(model.outcomes().mapNotNull(PolymarketCryptoOutcomeUM::quickBet)).isEmpty()
        assertThat(model.quickOrder()).isNull()
    }

    @ParameterizedTest
    @CsvSource(value = ["20", "null"], nullValues = ["null"])
    fun `GIVEN another window chosen WHEN a stake is picked THEN the sheet opens with it for the window on screen`(
        amount: BigDecimal?,
    ) = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        coEvery { getEvent(WALLET, "w2") } returns tradableEvent(index = 2).right()
        val model = createModel(this)
        model.onResume()
        runCurrent()
        val tabs = (model.uiState.value as PolymarketCryptoEventUM.Content).tabs
        (tabs[1] as TangemTabItemUM.Content).onClick()
        runCurrent()
        model.onOutcomeClick(assetId = "down-2")

        // Act
        model.onQuickBetClick("down-2", Action.Buy(amount = amount))

        // Assert
        assertThat(model.quickOrder()).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Buy(
                    userWalletId = WALLET,
                    eventId = "w2",
                    marketId = "market-2",
                    assetId = "down-2",
                    amount = amount,
                    closesAtMillis = cryptoWindowStart(3),
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(tradableEvent(index = 2)),
                ),
                eventTitle = "Bitcoin Up or Down 2",
                windowEndMillis = cryptoWindowStart(3),
            ),
        )
        assertThat(model.outcomes().mapNotNull(PolymarketCryptoOutcomeUM::quickBet)).isEmpty()
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN a held outcome WHEN cashing out is picked THEN the sheet opens the sale with the end of the window`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
            val positionId = PolymarketPositionId(conditionId = "condition-1", assetId = "up-1")
            heldFlow.value = PolymarketHeldPositions(shares = mapOf(positionId to heldShares(positionId)))
            val model = createModel(this)
            model.onResume()
            runCurrent()
            model.onOutcomeClick(assetId = "up-1")
            val offered = model.outcomes().first().quickBet?.map { it.action }

            // Act
            model.onQuickBetClick("up-1", Action.CashOut)

            // Assert
            assertThat(offered?.last()).isEqualTo(Action.CashOut)
            assertThat(model.quickOrder()).isEqualTo(
                PolymarketQuickOrderConfig(
                    order = PlacePredictionComponent.Params.Sell(
                        userWalletId = WALLET,
                        positionId = positionId,
                        marketId = "market-1",
                        closesAtMillis = cryptoWindowStart(2),
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(
                            PredictionsAnalytics.Category.None,
                        ),
                        analyticsEvent = PredictionsAnalytics.EventProperties.from(tradableEvent(index = 1)),
                    ),
                    eventTitle = "Bitcoin Up or Down 1",
                    windowEndMillis = cryptoWindowStart(2),
                ),
            )
        }

    @Test
    fun `GIVEN an open cash out menu WHEN balances get hidden THEN its amount is masked`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val positionId = PolymarketPositionId(conditionId = "condition-1", assetId = "up-1")
        heldFlow.value = PolymarketHeldPositions(shares = mapOf(positionId to heldShares(positionId)))
        val model = createModel(this)
        model.onResume()
        runCurrent()
        model.onOutcomeClick(assetId = "up-1")
        quoteFlow.value = mapOf(
            "up-1" to PolymarketLiveQuote(
                assetId = "up-1",
                bestBid = BigDecimal("0.5"),
                status = PolymarketLiveQuote.Status.LIVE,
            ),
        )
        advanceTimeBy(QUOTE_INTERVAL_MILLIS)
        runCurrent()
        val shownTitle = model.outcomes().first().quickBet?.last()?.title

        // Act
        isBalanceHidden.value = true
        runCurrent()

        // Assert
        assertThat(shownTitle).isEqualTo(
            resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList("$5.00")),
        )
        val cashOut = model.outcomes().first().quickBet?.last()
        assertThat(cashOut?.title).isEqualTo(
            resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList("***")),
        )
    }

    @Test
    fun `GIVEN a held outcome awaiting confirmation WHEN the menu opens THEN cashing out is off AND a pick of it opens nothing`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
            val positionId = PolymarketPositionId(conditionId = "condition-1", assetId = "up-1")
            heldFlow.value = PolymarketHeldPositions(shares = mapOf(positionId to heldShares(positionId)))
            val model = createModel(this)
            model.onResume()
            runCurrent()

            // Act
            heldFlow.value = heldFlow.value.copy(pendingIds = setOf(positionId))
            runCurrent()
            model.onOutcomeClick(assetId = "up-1")
            val row = model.outcomes().first().quickBet?.last()
            model.onQuickBetClick("up-1", Action.CashOut)

            // Assert
            assertThat(row).isEqualTo(
                PolymarketCryptoQuickBetUM(
                    action = Action.CashOut,
                    title = resourceReference(R.string.prediction_cash_out),
                    caption = resourceReference(R.string.prediction_crypto_confirming_order),
                    isEnabled = false,
                ),
            )
            assertThat(model.quickOrder()).isNull()
        }

    @Test
    fun `GIVEN nothing is held WHEN cashing out is picked THEN no sheet opens`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val model = createModel(this)
        model.onResume()
        runCurrent()
        model.onOutcomeClick(assetId = "up-1")

        // Act
        model.onQuickBetClick("up-1", Action.CashOut)

        // Assert
        assertThat(model.quickOrder()).isNull()
    }

    @Test
    fun `GIVEN an open menu WHEN its window ends THEN the menu closes and a pick opens nothing`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val model = createModel(this)
        model.onResume()
        runCurrent()
        model.onOutcomeClick(assetId = "up-1")

        // Act
        advanceTimeBy(CRYPTO_WINDOW_MILLIS)
        runCurrent()
        model.onQuickBetClick("up-1", Action.Buy(amount = BigDecimal(20)))

        // Assert
        assertThat(model.outcomes()).isEmpty()
        assertThat(model.quickOrder()).isNull()
    }

    @Test
    fun `GIVEN an open menu WHEN its window ends before the screen ticks THEN a pick opens nothing`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val model = createModel(this)
        runCurrent()
        model.onOutcomeClick(assetId = "up-1")
        val offered = model.outcomes().first().quickBet

        // Act
        advanceTimeBy(CRYPTO_WINDOW_MILLIS)
        model.onQuickBetClick("up-1", Action.Buy(amount = BigDecimal(20)))

        // Assert
        assertThat(offered).isNotNull()
        assertThat(model.quickOrder()).isNull()
    }

    @Test
    fun `GIVEN buttons on screen WHEN one is tapped after its window ended and before a tick THEN no menu opens`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
            val model = createModel(this)
            runCurrent()
            val wasEnabled = model.outcomes().first().isEnabled

            // Act
            advanceTimeBy(CRYPTO_WINDOW_MILLIS)
            model.onOutcomeClick(assetId = "up-1")

            // Assert
            assertThat(wasEnabled).isTrue()
            assertThat(model.outcomes().mapNotNull(PolymarketCryptoOutcomeUM::quickBet)).isEmpty()
        }

    @Test
    fun `GIVEN the menu of one outcome WHEN a pick comes for another outcome THEN nothing opens`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val model = createModel(this)
        runCurrent()
        model.onOutcomeClick(assetId = "down-1")

        // Act
        model.onQuickBetClick("up-1", Action.Buy(amount = BigDecimal(20)))

        // Assert
        assertThat(model.quickOrder()).isNull()
        assertThat(model.outcomes().last().quickBet).isNotNull()
    }

    @Test
    fun `GIVEN a menu closed because its outcome had nothing to offer WHEN it offers again THEN the menu stays closed`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
            val model = createModel(this)
            model.onResume()
            runCurrent()
            model.onOutcomeClick(assetId = "up-1")
            quoteFlow.value = mapOf("up-1" to liveQuote(bestAsk = null))
            advanceTimeBy(QUOTE_INTERVAL_MILLIS)
            runCurrent()
            val whileNothingOffered = model.outcomes().first()

            // Act
            quoteFlow.value = mapOf("up-1" to liveQuote(bestAsk = BigDecimal("0.4")))
            advanceTimeBy(QUOTE_INTERVAL_MILLIS)
            runCurrent()

            // Assert
            assertThat(whileNothingOffered.isEnabled).isFalse()
            assertThat(model.outcomes().first().isEnabled).isTrue()
            assertThat(model.outcomes().first().quickBet).isNull()
        }

    @Test
    fun `GIVEN an open menu WHEN the screen leaves the front THEN the menu is closed on return`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
        val model = createModel(this)
        model.onResume()
        runCurrent()
        model.onOutcomeClick(assetId = "up-1")

        // Act
        model.onPause()
        model.onResume()
        runCurrent()

        // Assert
        assertThat(model.outcomes().mapNotNull(PolymarketCryptoOutcomeUM::quickBet)).isEmpty()
    }

    @Test
    fun `GIVEN a blocked region WHEN an outcome is tapped THEN the restriction is explained AND no menu opens`() =
        runModelTest {
            // Arrange
            coEvery { getEvent(WALLET, "w1") } returns tradableEvent(index = 1).right()
            val model = createModel(this, createPredictionRegionAccess(isBlocked = true))
            runCurrent()

            // Act
            model.onOutcomeClick(assetId = "up-1")

            // Assert
            verify(exactly = 1) { messageSender.send(any<ModalMessage>()) }
            assertThat(model.outcomes().mapNotNull(PolymarketCryptoOutcomeUM::quickBet)).isEmpty()
            assertThat(model.quickOrder()).isNull()
        }

    @Test
    fun `GIVEN refreshes keep failing WHEN the screen is in front THEN outdated data is reported once`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()
        val model = createModel(this)
        runCurrent()
        coEvery { getEvent(WALLET, "w1") } returns PolymarketEventError.Network.left()

        // Act
        model.onResume()
        advanceTimeBy(3 * POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        verify(exactly = 1) {
            messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
        }
        assertThat(model.uiState.value).isInstanceOf(PolymarketCryptoEventUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN price stream and REST both turn stale together WHEN offline THEN snackbar is deduplicated through shared reporter`() =
        runModelTest {
            // Arrange
            val feed = PolymarketCryptoPriceFeed(
                channel = "price.crypto.twap",
                symbol = "btcusd",
                provider = "chainlink",
                windowSeconds = 60,
            )
            val event = createCryptoEvent(index = 1, priceFeed = feed)
            coEvery { getEvent(WALLET, "w1") } returns event.right()
            val model = createModel(this)
            model.onResume()
            priceFlow.value = PolymarketCryptoPriceSeries(
                points = listOf(PolymarketCryptoPricePoint(duringCryptoWindow(1) - 2_000, BigDecimal("100"))),
                status = PolymarketCryptoPriceSeries.Status.LIVE,
            )
            runCurrent()
            coEvery { getEvent(WALLET, "w1") } returns PolymarketEventError.Network.left()

            // Act
            priceFlow.value = priceFlow.value.copy(status = PolymarketCryptoPriceSeries.Status.STALE)
            advanceTimeBy(POLL_INTERVAL_MILLIS + RETRY_DELAY_MILLIS)
            runCurrent()

            // Assert
            val content = model.uiState.value as PolymarketCryptoEventUM.Content
            assertThat(content.isLive).isFalse()
            verify(exactly = 1) {
                messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
            }
        }

    @Test
    fun `GIVEN price stream recovers from stale WHEN a second outage happens immediately THEN snackbar is shown again`() =
        runModelTest {
            // Arrange
            val feed = PolymarketCryptoPriceFeed(
                channel = "price.crypto.twap",
                symbol = "btcusd",
                provider = "chainlink",
                windowSeconds = 60,
            )
            coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1, priceFeed = feed).right()
            val model = createModel(this)
            model.onResume()
            priceFlow.value = PolymarketCryptoPriceSeries(
                points = listOf(PolymarketCryptoPricePoint(duringCryptoWindow(1) - 3_000, BigDecimal("100"))),
                status = PolymarketCryptoPriceSeries.Status.LIVE,
            )
            runCurrent()

            // Act
            priceFlow.value = priceFlow.value.copy(status = PolymarketCryptoPriceSeries.Status.STALE)
            runCurrent()
            priceFlow.value = PolymarketCryptoPriceSeries(
                points = listOf(
                    PolymarketCryptoPricePoint(duringCryptoWindow(1) - 3_000, BigDecimal("100")),
                    PolymarketCryptoPricePoint(duringCryptoWindow(1) - 2_000, BigDecimal("101")),
                ),
                status = PolymarketCryptoPriceSeries.Status.LIVE,
            )
            runCurrent()
            val afterRecovery = model.uiState.value as PolymarketCryptoEventUM.Content
            priceFlow.value = priceFlow.value.copy(status = PolymarketCryptoPriceSeries.Status.STALE)
            runCurrent()

            // Assert
            assertThat(afterRecovery.isLive).isTrue()
            assertThat((model.uiState.value as PolymarketCryptoEventUM.Content).isLive).isFalse()
            verify(exactly = 2) {
                messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
            }
        }

    @Test
    fun `GIVEN content WHEN read more, the source and back are tapped THEN each does its own`() = runTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()
        val model = createModel(this)
        runCurrent()

        // Act
        model.onReadMoreClick()
        model.onResolutionSourceClick(url = "https://source")
        model.onBackClick()

        // Assert
        assertThat((model.uiState.value as PolymarketCryptoEventUM.Content).isDescriptionExpanded).isTrue()
        verify(exactly = 1) { urlOpener.openUrl("https://source") }
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN crypto event opened WHEN resumed repeatedly THEN EventScreenOpened is sent once`() = runModelTest {
        // Arrange
        val origin = PredictionsAnalytics.Origin.discovery(
            PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO),
        )
        val eventProps = PredictionsAnalytics.EventProperties(id = "w1", slug = "btc-5m", type = "crypto_up_down")
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()

        // Act
        val model = createModel(this, analyticsOrigin = origin, analyticsEvent = eventProps)
        model.onResume()
        runCurrent()
        model.onPause()
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.EventScreenOpened(origin = origin, event = eventProps),
            )
        }
    }

    @Test
    fun `GIVEN redirected crypto event WHEN opened THEN EventScreenOpened is not duplicated`() = runModelTest {
        // Arrange
        coEvery { getEvent(WALLET, "w1") } returns createCryptoEvent(index = 1).right()

        // Act
        val model = createModel(this, isAnalyticsOpenedReported = true)
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 0) {
            analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.EventScreenOpened::class))
        }
    }

    @Test
    fun `GIVEN crypto event with category WHEN quick bet buy picked THEN quick order receives EventDetails origin and event properties`() =
        runModelTest {
            // Arrange
            val category = PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO)
            val origin = PredictionsAnalytics.Origin.discovery(category)
            val shown = tradableEvent(index = 1)
            coEvery { getEvent(WALLET, "w1") } returns shown.right()
            val model = createModel(this, analyticsOrigin = origin)
            model.onResume()
            runCurrent()
            model.onOutcomeClick(assetId = "up-1")

            // Act
            model.onQuickBetClick(assetId = "up-1", action = Action.Buy(amount = BigDecimal(20)))

            // Assert
            assertThat(model.quickOrder()?.order?.orderOrigin)
                .isEqualTo(PredictionsAnalytics.Origin.eventDetails(category))
            assertThat(model.quickOrder()?.order?.analyticsEvent)
                .isEqualTo(PredictionsAnalytics.EventProperties.from(shown))
        }

    private fun createModel(
        testScope: TestScope,
        regionAccess: PredictionRegionAccess = createPredictionRegionAccess(),
        startMillis: Long = duringCryptoWindow(1),
        analyticsOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.Other,
        analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(id = "w1"),
        isAnalyticsOpenedReported: Boolean = false,
    ) = PolymarketCryptoEventModel(
        paramsContainer = MutableParamsContainer(
            value = PolymarketCryptoEventComponent.Params(
                eventId = "w1",
                userWalletId = WALLET,
                categoryLabel = "Crypto",
                analyticsOrigin = analyticsOrigin,
                analyticsEvent = analyticsEvent,
                isAnalyticsOpenedReported = isAnalyticsOpenedReported,
            ),
        ),
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        getEvent = getEvent,
        observePrices = observePrices,
        observeQuotes = observeQuotes,
        observeHeldPositions = observeHeld,
        clock = { startMillis + testScope.testScheduler.currentTime },
        clockFormat = clockFormat,
        router = router,
        messageSender = messageSender,
        regionAccess = regionAccess,
        urlOpener = urlOpener,
        analyticsEventHandler = analyticsEventHandler,
        getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
    ).also { model ->
        models.add(model)
        quickOrders[model] = FakeSlotHost(model.quickOrderNavigation)
    }

    private fun heldShares(id: PolymarketPositionId) = PolymarketHeldShares(
        id = id,
        size = BigDecimal("10"),
        avgPrice = BigDecimal("0.4"),
        curPrice = BigDecimal("0.5"),
    )

    private fun PolymarketCryptoEventModel.quickOrder(): PolymarketQuickOrderConfig? =
        quickOrders.getValue(this).configuration

    private fun runModelTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            models.forEach(PolymarketCryptoEventModel::onDestroy)
            models.clear()
        }
    }

    private fun liveQuote(bestAsk: BigDecimal?) = PolymarketLiveQuote(
        assetId = "up-1",
        bestAsk = bestAsk,
        status = PolymarketLiveQuote.Status.LIVE,
    )

    private fun PolymarketCryptoEventModel.outcomes(): List<PolymarketCryptoOutcomeUM> =
        (uiState.value as PolymarketCryptoEventUM.Content).footer.outcomes

    /** Window `w<index>` whose outcomes have a price and can be held. */
    private fun tradableEvent(index: Int): PolymarketEvent = createCryptoEvent(
        index = index,
        conditionId = "condition-$index",
        outcomes = listOf(
            createPolymarketOutcome(assetId = "up-$index", title = "Up", probability = BigDecimal("0.5")),
            createPolymarketOutcome(assetId = "down-$index", title = "Down", probability = BigDecimal("0.5")),
        ),
    )

    private companion object {
        val WALLET = UserWalletId("011")
        const val RETRY_DELAY_MILLIS = 2_000L
        const val POLL_INTERVAL_MILLIS = 10_000L
        const val ANSWER_DELAY_MILLIS = 1_000L
        const val QUOTE_INTERVAL_MILLIS = 300L
    }
}