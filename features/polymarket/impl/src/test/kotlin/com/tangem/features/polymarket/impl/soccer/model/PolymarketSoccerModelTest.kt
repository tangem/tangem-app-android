package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.core.res.R
import com.tangem.domain.polymarket.usecase.ObservePolymarketHeldPositionsUseCase
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.features.polymarket.impl.positions.model.createHeldShares
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketHistoryToken
import com.tangem.domain.polymarket.model.PolymarketPricePoint
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.usecase.ObservePolymarketSportsStateUseCase
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PredictionPriceError
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.domain.polymarket.usecase.GetPolymarketPriceHistoryUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionPricesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketSoccerEventUseCase
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderConfig
import com.tangem.features.polymarket.impl.soccer.PolymarketSoccerComponent
import com.tangem.features.polymarket.impl.soccer.ui.state.PolymarketSoccerCardUM
import com.tangem.features.polymarket.impl.soccer.ui.state.PolymarketSoccerUM
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketSoccerModelTest {
    private val getEvent: GetPolymarketSoccerEventUseCase = mockk()
    private val getMainEvent: GetPolymarketEventUseCase = mockk {
        coEvery { this@mockk(any(), any()) } returns soccerEvent(emptyList()).mainEvent().right()
    }
    private val getPrices: GetPredictionPricesUseCase = mockk {
        coEvery { this@mockk(any(), any()) } returns emptyMap<String, BigDecimal?>().right()
    }
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase = mockk {
        every { this@mockk(any()) } returns emptyFlow()
    }
    private val sports = MutableStateFlow(PolymarketSportsState(emptyMap()))
    private val observeSports: ObservePolymarketSportsStateUseCase = mockk {
        every { observeSoccer(any(), any(), any()) } returns sports
    }
    private val getHistory: GetPolymarketPriceHistoryUseCase = mockk {
        coEvery { getSoccerHistory(any(), any(), any()) } returns emptyMap()
    }
    private val heldPositions = MutableStateFlow(PolymarketHeldPositions())
    private val observeHeldPositions: ObservePolymarketHeldPositionsUseCase = mockk {
        every { this@mockk(any(), any()) } returns heldPositions
    }
    private val router: Router = mockk(relaxed = true)
    private val messages: UiMessageSender = mockk(relaxed = true)
    private val region: PredictionRegionAccess = mockk { every { isRestricted } returns false }
    private val urls: UrlOpener = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val wallet = UserWalletId("011")
    private var model: PolymarketSoccerModel? = null
    private var quickOrders: FakeSlotHost<PolymarketQuickOrderConfig>? = null

    @AfterEach
    fun tearDown() { model?.onDestroy() }

    @Test
    fun `GIVEN the soccer match toggle off WHEN resumed and retried THEN soccer endpoint is never called`() = runTest {
        // Arrange
        val model = createModel(enabled = false)

        // Act
        model.onResume()
        model.onRetry()
        advanceTimeBy(30_000)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { getEvent(any(), any(), any()) }
        coVerify(exactly = 0) { getMainEvent(any(), any()) }
        coVerify(exactly = 0) { getPrices(any(), any()) }
        coVerify(exactly = 0) { getHistory.getSoccerHistory(any(), any(), any()) }
        verify(exactly = 0) { observeQuotes(any()) }
        verify(exactly = 0) { observeSports.observeSoccer(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN active screen WHEN paused and resumed THEN polling stops and refreshes once immediately`() = runTest {
        // Arrange
        coEvery { getEvent(wallet, PolymarketMatchSport.SOCCER, "child") } returns soccerEvent(emptyList()).right()
        val model = createModel()
        coVerify(exactly = 0) { getEvent(any(), any(), any()) }
        model.onResume()
        model.onResume()
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        coVerify(exactly = 1) { getEvent(wallet, PolymarketMatchSport.SOCCER, "child") }
        coVerify(exactly = 1) { getMainEvent(wallet, "main") }

        // Act
        model.onPause()
        advanceTimeBy(30_000)
        runCurrent()
        coVerify(exactly = 1) { getEvent(any(), any(), any()) }
        coVerify(exactly = 1) { getMainEvent(any(), any()) }
        model.onResume()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEvent(wallet, PolymarketMatchSport.SOCCER, "child") }
        coVerify(exactly = 2) { getMainEvent(wallet, "main") }
        assertThat(model.uiState.value).isInstanceOf(PolymarketSoccerUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN american football route WHEN loaded THEN its sport layout is requested`() = runTest {
        // Arrange
        val sport = PolymarketMatchSport.AMERICAN_FOOTBALL
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(twoWayCard()), sport).right()
        val model = createModel(sport = sport)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEvent(wallet, sport, "child") }
        assertThat(model.uiState.value).isInstanceOf(PolymarketSoccerUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN in-flight request WHEN paused THEN request is cancelled and resume reloads`() = runTest {
        // Arrange
        val cancelled = CompletableDeferred<Unit>()
        coEvery { getEvent(any(), any(), any()) } coAnswers {
            try { awaitCancellation() } finally { cancelled.complete(Unit) }
        }
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        model.onPause()
        runCurrent()
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(emptyList()).right()
        model.onResume()
        runCurrent()

        // Assert
        assertThat(cancelled.isCompleted).isTrue()
        assertThat(model.uiState.value).isInstanceOf(PolymarketSoccerUM.Content::class.java)
        coVerify(exactly = 2) { getEvent(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN not a match WHEN first loaded THEN the event is reopened on the event screen`() = runTest {
        // Arrange
        coEvery { getEvent(any(), any(), any()) } returns PolymarketEventError.NotFound.left()
        val transform = slot<(List<Route>) -> List<Route>>()
        every { router.navigate(capture(transform), any()) } returns Unit
        val model = createModel()
        val match = PolymarketEventKind.Match(PolymarketMatchSport.SOCCER)
        val route = PolymarketRoute.EventDetails("child", wallet, categoryLabel = "Soccer", kind = match)
        val otherEvent = PolymarketRoute.EventDetails("other", wallet, kind = match)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(transform.captured(listOf(route))).containsExactly(
            route.copy(isAnalyticsOpenedReported = true, kind = PolymarketEventKind.Event),
        )
        assertThat(transform.captured(listOf(otherEvent))).containsExactly(otherEvent)
        assertThat(model.uiState.value).isNotEqualTo(PolymarketSoccerUM.Error)
        model.onDestroy()
    }

    @Test
    fun `GIVEN loaded match WHEN refresh answers not found THEN content is kept on the soccer screen`() = runTest {
        // Arrange
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(emptyList()).right()
        coEvery { getMainEvent(any(), any()) } returns PolymarketEventError.NotFound.left()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(30_000)
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(PolymarketSoccerUM.Content::class.java)
        verify(exactly = 0) { router.navigate(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN network failure WHEN retry succeeds THEN error is replaced with content`() = runTest {
        // Arrange
        coEvery { getEvent(any(), any(), any()) } returnsMany listOf(
            PolymarketEventError.Network.left(), soccerEvent(emptyList()).right(),
        )
        val model = createModel()
        model.onResume()
        runCurrent()
        assertThat(model.uiState.value).isEqualTo(PolymarketSoccerUM.Error)
        advanceTimeBy(30_000)
        coVerify(exactly = 1) { getEvent(any(), any(), any()) }

        // Act
        model.onRetry()
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(PolymarketSoccerUM.Content::class.java)
        coVerify(exactly = 2) { getEvent(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN content WHEN refresh fails repeatedly THEN retain content and respect notification cooldown`() = runTest {
        // Arrange
        val event = soccerEvent(emptyList())
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        coEvery { getMainEvent(any(), any()) } returnsMany listOf(
            PolymarketEventError.Network.left(), PolymarketEventError.Network.left(),
            event.mainEvent().right(), PolymarketEventError.Network.left(),
        )
        val model = createModel()
        model.onResume()
        runCurrent()
        val initial = model.uiState.value

        // Act
        repeat(2) { advanceTimeBy(10_000); runCurrent() }

        // Assert
        assertThat(model.uiState.value).isSameInstanceAs(initial)
        verify(exactly = 1) {
            messages.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
        }
        repeat(2) { advanceTimeBy(10_000); runCurrent() }
        coVerify(exactly = 4) { getMainEvent(wallet, "main") }
        verify(exactly = 1) { messages.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN ended match WHEN light REST refreshes THEN family is not repeatedly downloaded`() = runTest {
        // Arrange
        val event = soccerEvent(emptyList()).copy(isEnded = true)
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        coEvery { getMainEvent(any(), any()) } returns event.mainEvent().right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(30_000)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEvent(any(), any(), any()) }
        coVerify(exactly = 3) { getMainEvent(wallet, "main") }
        coVerify(exactly = 0) { getPrices(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN selected line and tab WHEN refreshed THEN selection and child order targets survive`() = runTest {
        // Arrange
        val card = soccerPickerCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        val event = soccerEvent(listOf(card)).let {
            it.copy(tabs = it.tabs + PolymarketSoccerTab(PolymarketSoccerTab.Key.FIRST_HALF, listOf(card)))
        }
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        val model = createModel()
        model.onResume()
        runCurrent()
        (content().tabs.last() as TangemTabItemUM.Content).onClick()
        model.onPositionChange("first_half/spreads", "p1")
        model.onReadMore()

        // Act
        advanceTimeBy(10_000)
        runCurrent()
        val selected = content().cards.single()
        model.onRules(requireNotNull(selected.rules))
        val picker = selected.content as PolymarketSoccerCardUM.Content.Picker
        model.onOutcomeClick(picker.outcomes.first().target)

        // Assert
        assertThat((content().tabs.last() as TangemTabItemUM.Content).isSelected).isTrue()
        assertThat(picker.selectedId).isEqualTo("p1")
        assertThat(content().isDescriptionExpanded).isTrue()
        assertThat(selected.rules?.description).isEqualTo("Rules p1")
        val market = card.markets.first { it.id == "p1" }
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = wallet,
                    eventId = "child-p1",
                    marketId = "p1",
                    assetId = "p1-left",
                    market = market.withMatchIcon(),
                    outcomePresentation = PolymarketOutcomePresentation(
                        title = stringReference("HOM +1.5"),
                        accent = PolymarketOutcomeAccent.Info,
                    ),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN market of a child event WHEN outcome tapped THEN order opens with the loaded market`() = runTest {
        // Arrange
        val card = soccerPickerCard()
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        val model = createModel()
        model.onResume()
        runCurrent()
        val market = card.markets.first()
        val outcome = market.outcomes.first()

        // Act
        model.onOutcomeClick(PolymarketSoccerCardUM.Target(market.eventId, market.id, outcome.assetId))

        // Assert
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = wallet,
                    eventId = market.eventId,
                    marketId = market.id,
                    assetId = outcome.assetId,
                    market = market.withMatchIcon(),
                    outcomePresentation = PolymarketOutcomePresentation(
                        title = stringReference("AWY -1.5"),
                        accent = PolymarketOutcomeAccent.Error,
                    ),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN market of the match itself WHEN outcome tapped THEN order opens with the loaded market`() = runTest {
        // Arrange
        val card = threeWayCard().let {
            it.copy(markets = it.markets.map { m -> m.copy(eventId = "main", volume = null) })
        }
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        val model = createModel()
        model.onResume()
        runCurrent()
        val market = card.markets.first()
        val outcome = market.outcomes.first()

        // Act
        model.onOutcomeClick(PolymarketSoccerCardUM.Target(market.eventId, market.id, outcome.assetId))

        // Assert
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = wallet,
                    eventId = "main",
                    marketId = market.id,
                    assetId = outcome.assetId,
                    market = market.withMatchIcon(),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN NFL spreads market sharing match eventId WHEN outcome tapped THEN quick order receives loaded market`() =
        runTest {
            // Arrange
            val rawCard = soccerPickerCard(key = PolymarketSoccerCard.Key.SPREADS)
            val card = rawCard.copy(markets = rawCard.markets.map { it.copy(eventId = "main") })
            val nflMatch = soccerEvent(listOf(card), sport = PolymarketMatchSport.AMERICAN_FOOTBALL)
            coEvery { getEvent(any(), any(), any()) } returns nflMatch.right()
            val model = createModel(sport = PolymarketMatchSport.AMERICAN_FOOTBALL, fastOrders = true)
            model.onResume()
            runCurrent()
            val market = card.markets.first()
            val outcome = market.outcomes.first { it.assetId == "${market.id}-left" }

            // Act
            model.onOutcomeClick(PolymarketSoccerCardUM.Target(market.eventId, market.id, outcome.assetId))

            // Assert
            assertThat(quickOrders?.configuration).isEqualTo(
                PolymarketQuickOrderConfig(
                    order = PlacePredictionComponent.Params.Buy(
                        userWalletId = wallet,
                        eventId = "main",
                        marketId = market.id,
                        assetId = outcome.assetId,
                        market = market.withMatchIcon(),
                        outcomePresentation = PolymarketOutcomePresentation(
                            title = stringReference("HOM +1.5"),
                            accent = PolymarketOutcomeAccent.Info,
                        ),
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "main",
                            slug = "match",
                            type = "american_football",
                        ),
                    ),
                    eventTitle = nflMatch.title,
                    windowEndMillis = null,
                ),
            )
            verify(exactly = 0) { router.push(any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN three-way card WHEN draw tapped THEN order shows the draw pick`() = runTest {
        // Arrange
        val card = threeWayCard().let {
            it.copy(markets = it.markets.map { m -> m.copy(eventId = "main", volume = null) })
        }
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        model.onOutcomeClick(PolymarketSoccerCardUM.Target("main", "middle", "middle-yes"))

        // Assert
        val middleMarket = card.markets.first { it.id == "middle" }
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = wallet,
                    eventId = "main",
                    marketId = "middle",
                    assetId = "middle-yes",
                    market = middleMarket.withMatchIcon(),
                    outcomePresentation = PolymarketOutcomePresentation(
                        title = resourceReference(R.string.prediction_sports_draw),
                        accent = PolymarketOutcomeAccent.Neutral,
                    ),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN fast orders WHEN outcome tapped THEN the quick order sheet opens with no window`() = runTest {
        // Arrange
        val card = soccerPickerCard()
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        val model = createModel(fastOrders = true)
        model.onResume()
        runCurrent()
        val market = card.markets.first()
        val outcome = market.outcomes.first()

        // Act
        model.onOutcomeClick(PolymarketSoccerCardUM.Target(market.eventId, market.id, outcome.assetId))

        // Assert
        assertThat(quickOrders?.configuration).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Buy(
                    userWalletId = wallet,
                    eventId = market.eventId,
                    marketId = market.id,
                    assetId = outcome.assetId,
                    market = market.withMatchIcon(),
                    outcomePresentation = PolymarketOutcomePresentation(
                        title = stringReference("AWY -1.5"),
                        accent = PolymarketOutcomeAccent.Error,
                    ),
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(soccerEvent(listOf(card))),
                ),
                eventTitle = soccerEvent(listOf(card)).title,
                windowEndMillis = null,
            ),
        )
        verify(exactly = 0) { router.push(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN fast orders before the match is loaded WHEN outcome tapped THEN the order screen opens`() = runTest {
        // Arrange
        val model = createModel(fastOrders = true)

        // Act
        model.onOutcomeClick(PolymarketSoccerCardUM.Target("child", "market", "token"))

        // Assert
        assertThat(quickOrders?.configuration).isNull()
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = wallet,
                    eventId = "child",
                    marketId = "market",
                    assetId = "token",
                    analyticsEvent = PredictionsAnalytics.EventProperties(id = "child", type = "soccer"),
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a held outcome WHEN the match loads THEN its button is marked AND the card shows the bet`() = runTest {
        // Arrange
        heldOnHome()
        val model = createModel()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        val card = content().cards.single()
        val outcomes = (card.content as PolymarketSoccerCardUM.Content.Buttons).outcomes
        assertThat(outcomes.map { it.hasPrediction }).containsExactly(true, false, false).inOrder()
        assertThat(card.bets.map { it.assetId to it.isCashOutEnabled }).containsExactly("left-yes" to true)
        model.onDestroy()
    }

    @Test
    fun `GIVEN fast orders and a held outcome WHEN cashed out THEN the quick sheet opens the sale of the pick`() = runTest {
        // Arrange
        heldOnHome()
        val model = createModel(fastOrders = true)
        model.onResume()
        runCurrent()

        // Act
        model.onCashOutClick(content().cards.single().bets.single())

        // Assert
        assertThat(quickOrders?.configuration).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Sell(
                    userWalletId = wallet,
                    positionId = HOME_POSITION,
                    marketId = "left",
                    outcomePresentation = HOME_PICK,
                    orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
                eventTitle = "Home vs Away",
                windowEndMillis = null,
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN fast orders off and a held outcome WHEN cashed out THEN the sale screen opens with the pick`() = runTest {
        // Arrange
        heldOnHome()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        model.onCashOutClick(content().cards.single().bets.single())

        // Assert
        verify {
            router.push(
                PolymarketRoute.ClosePosition(
                    userWalletId = wallet,
                    positionId = HOME_POSITION,
                    marketId = "left",
                    outcomePresentation = HOME_PICK,
                    orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                    analyticsEvent = PredictionsAnalytics.EventProperties(
                        id = "main",
                        slug = "match",
                        type = "soccer",
                    ),
                ),
            )
        }
        assertThat(quickOrders?.configuration).isNull()
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN held positions WHEN sports toggle varies THEN my bets follow it`(sports: Boolean) = runTest {
        // Arrange
        heldOnHome()
        val model = createModel(sports = sports)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(content().myBets != null).isEqualTo(sports)
        model.onDestroy()
    }

    @Test
    fun `GIVEN the my bets sheet open WHEN dismissed THEN the sheet closes`() = runTest {
        // Arrange
        heldOnHome()
        val model = createModel()
        model.onResume()
        runCurrent()
        model.onMyBetsClick()

        // Act
        model.onMyBetsDismiss()

        // Assert
        assertThat(content().myBets?.isSheetShown).isFalse()
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the my bets sheet open WHEN cashed out and dismissed THEN the sale opens once after the dismissal`(
        fastOrders: Boolean,
    ) = runTest {
        // Arrange
        heldOnHome()
        val model = createModel(fastOrders = fastOrders)
        model.onResume()
        runCurrent()
        model.onMyBetsClick()
        val bet = content().myBets!!.groups.single().bets.single()

        // Act
        model.onCashOutClick(bet)
        model.onMyBetsDismiss()
        model.onMyBetsDismiss()

        // Assert
        if (fastOrders) {
            assertThat(quickOrders?.configuration?.order).isEqualTo(
                PlacePredictionComponent.Params.Sell(
                    userWalletId = wallet,
                    positionId = HOME_POSITION,
                    marketId = "left",
                    outcomePresentation = HOME_PICK,
                    orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
            )
        } else {
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = HOME_POSITION,
                        marketId = "left",
                        outcomePresentation = HOME_PICK,
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "main",
                            slug = "match",
                            type = "soccer",
                        ),
                    ),
                )
            }
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a cash out closing the my bets sheet WHEN tapped again before dismissal THEN sale opens once`() =
        runTest {
            // Arrange
            heldOnHome()
            val model = createModel()
            model.onResume()
            runCurrent()
            model.onMyBetsClick()
            val bet = content().myBets!!.groups.single().bets.single()

            // Act
            model.onCashOutClick(bet)
            model.onCashOutClick(bet)
            model.onMyBetsDismiss()
            advanceTimeBy(1_001)

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = HOME_POSITION,
                        marketId = "left",
                        outcomePresentation = HOME_PICK,
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "main",
                            slug = "match",
                            type = "soccer",
                        ),
                    ),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a cash out closing the my bets sheet WHEN screen pauses before dismissal THEN sale does not open`() =
        runTest {
            // Arrange
            heldOnHome()
            val model = createModel()
            model.onResume()
            runCurrent()
            model.onMyBetsClick()
            model.onCashOutClick(content().myBets!!.groups.single().bets.single())

            // Act
            model.onPause()
            advanceTimeBy(1_001)

            // Assert
            verify(exactly = 0) { router.push(ofType<PolymarketRoute.ClosePosition>()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a held spread outcome WHEN cashed out THEN the sale screen gets the card presentation`() = runTest {
        // Arrange
        heldOnAwaySpread()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        model.onCashOutClick(content().cards.single().bets.single())
        model.onDestroy()

        // Assert
        verify {
            router.push(
                PolymarketRoute.ClosePosition(
                    userWalletId = wallet,
                    positionId = AWAY_SPREAD_POSITION,
                    marketId = "p1",
                    outcomePresentation = PolymarketOutcomePresentation(
                        title = stringReference("AWY -1.5"),
                        accent = PolymarketOutcomeAccent.Error,
                    ),
                    orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
            )
        }
    }

    @Test
    fun `GIVEN fast orders and a held spread outcome WHEN cashed out THEN the sale gets the card presentation`() =
        runTest {
            // Arrange
            heldOnAwaySpread()
            val model = createModel(fastOrders = true)
            model.onResume()
            runCurrent()

            // Act
            model.onCashOutClick(content().cards.single().bets.single())
            model.onDestroy()

            // Assert
            assertThat(quickOrders?.configuration?.order).isEqualTo(
                PlacePredictionComponent.Params.Sell(
                    userWalletId = wallet,
                    positionId = AWAY_SPREAD_POSITION,
                    marketId = "p1",
                    outcomePresentation = PolymarketOutcomePresentation(
                        title = stringReference("AWY -1.5"),
                        accent = PolymarketOutcomeAccent.Error,
                    ),
                    orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                    analyticsEvent = SOCCER_EVENT_PROPERTIES,
                ),
            )
        }

    @Test
    fun `GIVEN a held spread outcome with blank button label WHEN cashed out THEN keeps signed spread line`() =
        runTest {
            // Arrange
            val base = soccerPickerCard()
            val content = base.content as PolymarketSoccerCard.Content.SidePicker
            val card = base.copy(
                markets = base.markets.map { market ->
                    market.copy(
                        conditionId = "condition-${market.id}",
                        volume = null,
                        outcomes = market.outcomes.map { outcome ->
                            if (outcome.assetId == AWAY_SPREAD_POSITION.assetId) {
                                outcome.copy(title = "Away")
                            } else {
                                outcome
                            }
                        },
                    )
                },
                content = content.copy(
                    positions = content.positions.map { position ->
                        position.copy(buttons = position.buttons.map { it.copy(label = " ") })
                    },
                ),
            )
            coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
            heldPositions.value = PolymarketHeldPositions(
                shares = mapOf(AWAY_SPREAD_POSITION to createHeldShares(AWAY_SPREAD_POSITION)),
            )
            val model = createModel()
            model.onResume()
            runCurrent()

            // Act
            model.onCashOutClick(content().cards.single().bets.single())
            model.onDestroy()

            // Assert
            verify {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = AWAY_SPREAD_POSITION,
                        marketId = "p1",
                        outcomePresentation = PolymarketOutcomePresentation(
                            title = stringReference("Away -1.5"),
                            accent = PolymarketOutcomeAccent.Error,
                        ),
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                        analyticsEvent = SOCCER_EVENT_PROPERTIES,
                    ),
                )
            }
        }

    @Test
    fun `GIVEN a cash out from the my bets sheet WHEN the dismissal never comes THEN the sale opens once after the timeout`() =
        runTest {
            // Arrange
            heldOnHome()
            val model = createModel()
            model.onResume()
            runCurrent()
            model.onMyBetsClick()
            model.onCashOutClick(content().myBets!!.groups.single().bets.single())

            // Act
            advanceTimeBy(1_001)

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = HOME_POSITION,
                        marketId = "left",
                        outcomePresentation = HOME_PICK,
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "main",
                            slug = "match",
                            type = "soccer",
                        ),
                    ),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a cash out run by the timeout WHEN the late dismissal comes THEN the sale is not opened again`() =
        runTest {
            // Arrange
            heldOnHome()
            val model = createModel()
            model.onResume()
            runCurrent()
            model.onMyBetsClick()
            model.onCashOutClick(content().myBets!!.groups.single().bets.single())
            advanceTimeBy(1_001)

            // Act
            model.onMyBetsDismiss()

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.ClosePosition(
                        userWalletId = wallet,
                        positionId = HOME_POSITION,
                        marketId = "left",
                        outcomePresentation = HOME_PICK,
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                        analyticsEvent = PredictionsAnalytics.EventProperties(
                            id = "main",
                            slug = "match",
                            type = "soccer",
                        ),
                    ),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a cash out from the my bets sheet WHEN the sheet reopens before the dismissal THEN the sale is dropped`() =
        runTest {
            // Arrange
            heldOnHome()
            val model = createModel()
            model.onResume()
            runCurrent()
            model.onMyBetsClick()
            model.onCashOutClick(content().myBets!!.groups.single().bets.single())

            // Act
            model.onMyBetsClick()
            advanceTimeBy(1_001)

            // Assert
            assertThat(content().myBets?.isSheetShown).isTrue()
            verify(exactly = 0) { router.push(ofType<PolymarketRoute.ClosePosition>()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN the my bets sheet open WHEN held positions empty and come back THEN the sheet closes and stays closed`() =
        runTest {
            // Arrange
            heldOnHome()
            val held = heldPositions.value
            val model = createModel()
            model.onResume()
            runCurrent()
            model.onMyBetsClick()

            // Act
            heldPositions.value = PolymarketHeldPositions()
            runCurrent()
            val afterEmpty = content().myBets
            heldPositions.value = held
            runCurrent()

            // Assert
            assertThat(afterEmpty).isNull()
            assertThat(content().myBets?.isSheetShown).isFalse()
            model.onDestroy()
        }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the my bets sheet open WHEN cashed out THEN the sheet closes and the sale waits for the dismissal`(
        fastOrders: Boolean,
    ) = runTest {
        // Arrange
        heldOnHome()
        val model = createModel(fastOrders = fastOrders)
        model.onResume()
        runCurrent()
        model.onMyBetsClick()

        // Act
        model.onCashOutClick(content().myBets!!.groups.single().bets.single())
        runCurrent()

        // Assert
        assertThat(content().myBets?.isSheetShown).isFalse()
        assertThat(quickOrders?.configuration).isNull()
        verify(exactly = 0) { router.push(ofType<PolymarketRoute.ClosePosition>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a held outcome WHEN the tracker holds another one pending THEN that one is confirming`() = runTest {
        // Arrange
        heldOnHome()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        heldPositions.value = heldPositions.value.copy(
            pendingIds = setOf(PolymarketPositionId(conditionId = "condition-right", assetId = "right-yes")),
        )
        runCurrent()

        // Assert
        val bets = content().cards.single().bets
        assertThat(bets.map { it.assetId to it.isCashOutEnabled })
            .containsExactly(HOME_POSITION.assetId to true, "right-yes" to false)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a shown bet WHEN its sale turns pending before the tap THEN cash out opens nothing`() = runTest {
        // Arrange
        heldOnHome()
        val model = createModel(fastOrders = true)
        model.onResume()
        runCurrent()
        val shownBet = content().cards.single().bets.single()
        heldPositions.value = heldPositions.value.copy(pendingIds = setOf(HOME_POSITION))
        runCurrent()

        // Act
        model.onCashOutClick(shownBet)

        // Assert
        assertThat(quickOrders?.configuration).isNull()
        verify(exactly = 0) { router.push(any()) }
        model.onDestroy()
    }

    private fun heldOnAwaySpread() {
        val card = soccerPickerCard().let { card ->
            card.copy(markets = card.markets.map { it.copy(conditionId = "condition-${it.id}", volume = null) })
        }
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        heldPositions.value = PolymarketHeldPositions(
            shares = mapOf(AWAY_SPREAD_POSITION to createHeldShares(AWAY_SPREAD_POSITION)),
        )
    }

    private fun heldOnHome() {
        val card = threeWayCard().let { card ->
            card.copy(markets = card.markets.map { it.copy(conditionId = "condition-${it.id}", volume = null) })
        }
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        heldPositions.value = PolymarketHeldPositions(
            shares = mapOf(HOME_POSITION to createHeldShares(HOME_POSITION)),
        )
    }

    @Test
    fun `GIVEN restricted region WHEN outcome tapped THEN order does not open`() = runTest {
        // Arrange
        every { region.isRestricted } returns true
        val model = createModel()

        // Act
        model.onOutcomeClick(PolymarketSoccerCardUM.Target("child", "market", "token"))

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
        verify(exactly = 1) { messages.send(regionRestrictionsMessage()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN batched prices WHEN selected position and tab change THEN latest prices survive stale REST`() = runTest {
        // Arrange
        val card = soccerPickerCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        val event = soccerEvent(listOf(card)).let {
            it.copy(tabs = it.tabs + PolymarketSoccerTab(PolymarketSoccerTab.Key.FIRST_HALF, listOf(card)))
        }
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        coEvery { getPrices(any(), any()) } returns mapOf("p1-left" to BigDecimal("0.61")).right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        (content().tabs.last() as TangemTabItemUM.Content).onClick()
        model.onPositionChange("first_half/spreads", "p1")
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        val picker = content().cards.single().content as PolymarketSoccerCardUM.Content.Picker
        assertThat(picker.selectedId).isEqualTo("p1")
        assertThat(picker.outcomes.first().price).isEqualTo(stringReference("61¢"))
        coVerify(exactly = 2) { getPrices(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN backgrounded live match WHEN resume REST is pending THEN no old phase price requests start`() = runTest {
        // Arrange
        val card = soccerPickerCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        val event = soccerEvent(listOf(card))
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        val model = createModel()
        model.onResume()
        runCurrent()
        model.onPause()
        val response = CompletableDeferred<PolymarketEvent>()
        coEvery { getMainEvent(any(), any()) } coAnswers { response.await().right() }

        // Act
        model.onResume()
        advanceTimeBy(30_000)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getPrices(any(), any()) }
        coEvery { getEvent(any(), any(), any()) } returns event.copy(isEnded = true).right()
        response.complete(event.mainEvent().copy(isEnded = true))
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        coVerify(exactly = 1) { getPrices(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN REST and batch failures WHEN both report stale data THEN one shared notification is shown`() = runTest {
        // Arrange
        val card = soccerPickerCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        coEvery { getMainEvent(any(), any()) } returns PolymarketEventError.Network.left()
        coEvery { getPrices(any(), any()) } returns PredictionPriceError.Network.left()
        val model = createModel()

        // Act
        model.onResume()
        runCurrent()
        advanceTimeBy(20_000)
        runCurrent()

        // Assert
        verify(exactly = 1) {
            messages.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN live Sports WS WHEN ended before REST THEN stop prices until final snapshot succeeds`() = runTest {
        // Arrange
        val card = soccerPickerCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        val event = soccerEvent(listOf(card))
        coEvery { getEvent(any(), any(), any()) } returnsMany listOf(
            event.right(), PolymarketEventError.Network.left(), event.right(), event.copy(isEnded = true).right(),
        )
        coEvery { getPrices(any(), any()) } returns mapOf("p2-left" to BigDecimal("0.61")).right()
        val model = createModel()
        model.onResume()
        runCurrent()
        val originalCards = content().cards
        val originalTabs = content().tabs

        // Act
        sports.value = PolymarketSportsState(mapOf("main" to soccerGame(event, ended = true)))
        runCurrent()

        // Assert
        assertThat(content().sports.isLiveBadgeShown).isFalse()
        assertThat(content().cards).isSameInstanceAs(originalCards)
        assertThat(content().tabs).isSameInstanceAs(originalTabs)
        repeat(2) { advanceTimeBy(10_000); runCurrent() }
        coVerify(exactly = 1) { getPrices(any(), any()) }
        coVerify(exactly = 4) { getEvent(any(), any(), any()) }
        val picker = content().cards.single().content as PolymarketSoccerCardUM.Content.Picker
        assertThat(picker.outcomes.first().price).isEqualTo(stringReference("—"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN reconnect revision WHEN it changes THEN refresh once without needing a score change`() = runTest {
        // Arrange
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(emptyList()).right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        sports.value = PolymarketSportsState(emptyMap(), resnapshotRevision = 1)
        runCurrent()
        sports.value = sports.value.copy()
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEvent(any(), any(), any()) }
        coVerify(exactly = 1) { getMainEvent(wallet, "main") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN unconfirmed socket completion WHEN a newer frame reopens the match THEN prices resume`() = runTest {
        // Arrange
        val card = soccerPickerCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        val event = soccerEvent(listOf(card))
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        val model = createModel()
        model.onResume()
        runCurrent()
        sports.value = PolymarketSportsState(mapOf("main" to soccerGame(event, ended = true)))
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()
        coVerify(exactly = 1) { getPrices(any(), any()) }

        // Act
        sports.value = PolymarketSportsState(mapOf("main" to soccerGame(event, ended = false)))
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        assertThat(content().sports.isLiveBadgeShown).isTrue()
        coVerify(exactly = 3) { getPrices(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a prematch REST match WHEN the socket game goes live without a score THEN kickoff is hidden`() = runTest {
        // Arrange
        val event = soccerEvent(emptyList()).copy(
            score = null, isLive = false, period = null, startTime = Instant.parse("2026-11-12T20:00:00Z"),
        )
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        val model = createModel()
        model.onResume()
        runCurrent()
        val prematchKickoff = content().kickoff

        // Act
        sports.value = PolymarketSportsState(
            mapOf("main" to soccerGame(event, ended = false).copy(score = null, period = "SUS")),
        )
        runCurrent()

        // Assert
        assertThat(prematchKickoff).isNotNull()
        assertThat(content().kickoff).isNull()
        assertThat(content().sports.isLiveBadgeShown).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN live chart history failure WHEN quotes and REST update THEN retry only on REST and resume after fresh snapshot`() = runTest {
        // Arrange
        val card = threeWayCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null, eventId = "main") }) }
        val event = soccerEvent(listOf(card))
        val quotes = MutableStateFlow(emptyMap<String, PolymarketLiveQuote>())
        every { observeQuotes(any()) } returns quotes
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        coEvery { getMainEvent(any(), any()) } returns event.mainEvent().right()
        val model = createModel()
        model.onResume()
        runCurrent()
        coVerify(exactly = 1) { getHistory.getSoccerHistory(any(), any(), any()) }

        // Act
        repeat(3) { index ->
            quotes.value = mapOf("left-yes" to PolymarketLiveQuote(
                "left-yes", bestBid = BigDecimal("0.4"), bestAsk = BigDecimal("0.44"),
                updatedAtMillis = index.toLong(), status = PolymarketLiveQuote.Status.LIVE,
            ))
            advanceTimeBy(300)
            runCurrent()
        }

        // Assert
        coVerify(exactly = 1) { getHistory.getSoccerHistory(any(), any(), any()) }
        advanceTimeBy(9_100)
        runCurrent()
        coVerify(exactly = 2) { getHistory.getSoccerHistory(any(), any(), any()) }
        verify(exactly = 1) { observeQuotes(any()) }
        model.onPause()
        val response = CompletableDeferred<PolymarketEvent>()
        coEvery { getMainEvent(any(), any()) } coAnswers { response.await().right() }
        model.onResume()
        advanceTimeBy(30_000)
        runCurrent()
        coVerify(exactly = 2) { getHistory.getSoccerHistory(any(), any(), any()) }
        response.complete(event.mainEvent())
        runCurrent()
        coVerify(exactly = 3) { getHistory.getSoccerHistory(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN loaded chart WHEN structural refresh fails THEN keep history visible`() = runTest {
        // Arrange
        val card = threeWayCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        coEvery { getMainEvent(any(), any()) } returns PolymarketEventError.Network.left()
        coEvery { getHistory.getSoccerHistory(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { listOf(
                PolymarketPricePoint(1_789_999_880_000, BigDecimal("0.4")),
                PolymarketPricePoint(1_789_999_940_000, BigDecimal("0.5")),
            ).right() }
        }
        val model = createModel()
        model.onResume()
        runCurrent()
        val chart = model.chartState.value!!.chart

        // Act
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        assertThat(model.chartState.value!!.chart).isEqualTo(chart)
        coVerify(exactly = 1) { getHistory.getSoccerHistory(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN open soccer screen WHEN ten minutes pass THEN poll main without downloading family`() = runTest {
        // Arrange
        coEvery { getEvent(wallet, PolymarketMatchSport.SOCCER, "child") } returns soccerEvent(emptyList()).right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(600_000)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEvent(wallet, PolymarketMatchSport.SOCCER, "child") }
        coVerify(exactly = 60) { getMainEvent(wallet, "main") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN main reports ended WHEN full response is stale then fresh THEN only fresh family prices freeze`() = runTest {
        // Arrange
        val card = soccerPickerCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        val event = soccerEvent(listOf(card)).copy(dataFetchedAt = Instant.ofEpochSecond(10))
        val finalCard = card.copy(markets = card.markets.map { market -> market.copy(
            outcomes = market.outcomes.map { it.copy(probability = BigDecimal("0.75")) },
        ) })
        val finalEvent = soccerEvent(listOf(finalCard)).copy(isEnded = true, dataFetchedAt = Instant.ofEpochSecond(21))
        coEvery { getEvent(any(), any(), any()) } returnsMany listOf(
            event.right(), event.copy(isEnded = true, dataFetchedAt = Instant.ofEpochSecond(19)).right(), finalEvent.right(),
        )
        coEvery { getMainEvent(wallet, "main") } returns event.mainEvent().copy(
            isEnded = true, dataFetchedAt = Instant.ofEpochSecond(20),
        ).right()
        coEvery { getPrices(any(), any()) } returns mapOf("p2-left" to BigDecimal("0.61")).right()
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(10_000)
        runCurrent()
        val beforeFinal = (content().cards.single().content as PolymarketSoccerCardUM.Content.Picker).outcomes.first().price
        advanceTimeBy(10_000)
        runCurrent()
        advanceTimeBy(30_000)
        runCurrent()

        // Assert
        assertThat(beforeFinal).isEqualTo(stringReference("61¢"))
        val afterFinal = (content().cards.single().content as PolymarketSoccerCardUM.Content.Picker).outcomes.first().price
        assertThat(afterFinal).isEqualTo(stringReference("75¢"))
        coVerify(exactly = 1) { getEvent(wallet, PolymarketMatchSport.SOCCER, "child") }
        coVerify(exactly = 2) { getEvent(wallet, PolymarketMatchSport.SOCCER, "main") }
        coVerify(atMost = 2) { getPrices(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN light refresh in flight WHEN paused THEN cancel it and resume with main event only`() = runTest {
        // Arrange
        val event = soccerEvent(emptyList())
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        val cancelled = CompletableDeferred<Unit>()
        coEvery { getMainEvent(any(), any()) } coAnswers {
            try { awaitCancellation() } finally { cancelled.complete(Unit) }
        }
        val model = createModel()
        model.onResume()
        advanceTimeBy(10_000)
        runCurrent()

        // Act
        model.onPause()
        runCurrent()
        coEvery { getMainEvent(any(), any()) } returns event.mainEvent().right()
        model.onResume()
        runCurrent()

        // Assert
        assertThat(cancelled.isCompleted).isTrue()
        coVerify(exactly = 1) { getEvent(any(), any(), any()) }
        coVerify(exactly = 2) { getMainEvent(wallet, "main") }
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(strings = ["older", "timestamp missing", "event id", "game id"])
    fun `GIVEN a loaded match WHEN main response is invalid THEN retain prices and report stale data`(kind: String) = runTest {
        // Arrange
        val event = soccerEvent(emptyList()).copy(dataFetchedAt = Instant.ofEpochSecond(10))
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        val update = when (kind) {
            "older" -> event.mainEvent().copy(dataFetchedAt = Instant.ofEpochSecond(9))
            "timestamp missing" -> event.mainEvent().copy(dataFetchedAt = null)
            "event id" -> event.mainEvent().copy(id = "other")
            "game id" -> event.mainEvent().copy(gameId = "other")
            else -> error("Unexpected case: $kind")
        }
        coEvery { getMainEvent(any(), any()) } returns update.right()
        val model = createModel()
        model.onResume()
        runCurrent()
        val initial = model.uiState.value

        // Act
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isSameInstanceAs(initial)
        verify(exactly = 1) { messages.send(any()) }
        coVerify(exactly = 1) { getEvent(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN incomplete main markets WHEN refreshing THEN old chart series do not receive fresh REST updates`() = runTest {
        // Arrange
        val card = threeWayCard().let { it.copy(markets = it.markets.map { m -> m.copy(eventId = "main", volume = null) }) }
        val event = soccerEvent(listOf(card))
        coEvery { getEvent(any(), any(), any()) } returns event.right()
        coEvery { getMainEvent(any(), any()) } returnsMany listOf(
            event.mainEvent().copy(markets = card.markets.drop(1)).right(), event.mainEvent().right(),
        )
        val model = createModel()
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(10_000)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getMainEvent(wallet, "main") }
        coVerify(exactly = 1) { getHistory.getSoccerHistory(any(), any(), any()) }
        advanceTimeBy(10_000)
        runCurrent()
        coVerify(exactly = 2) { getMainEvent(wallet, "main") }
        coVerify(exactly = 2) { getHistory.getSoccerHistory(any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the soccer match toggle on WHEN a match loads THEN the chart and its history are loaded`() = runTest {
        // Arrange
        val card = threeWayCard().let { it.copy(markets = it.markets.map { m -> m.copy(volume = null) }) }
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(listOf(card)).right()
        val model = createModel()

        // Act
        model.onResume()
        runCurrent()
        val state = model.uiState.value
        val isChartShown = model.chartState.value != null
        model.onDestroy()

        // Assert
        assertThat(state).isInstanceOf(PolymarketSoccerUM.Content::class.java)
        assertThat(isChartShown).isTrue()
        coVerify(exactly = 1) { getHistory.getSoccerHistory(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a child market with blank icons WHEN outcome tapped THEN order receives league logo fallback`() =
        runTest {
            // Arrange
            val rawCard = soccerPickerCard()
            val card = rawCard.copy(markets = rawCard.markets.map { it.copy(iconUrl = "", imageUrl = "") })
            val baseEvent = soccerEvent(listOf(card))
            val match = baseEvent.copy(
                iconUrl = "",
                imageUrl = null,
                league = baseEvent.league.copy(imageUrl = "league.png"),
            )
            coEvery { getEvent(any(), any(), any()) } returns match.right()
            val model = createModel()
            model.onResume()
            runCurrent()
            val market = card.markets.first()
            val outcome = market.outcomes.first()

            // Act
            model.onOutcomeClick(PolymarketSoccerCardUM.Target(market.eventId, market.id, outcome.assetId))

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = market.eventId,
                        marketId = market.id,
                        assetId = outcome.assetId,
                        market = market.copy(iconUrl = "league.png", imageUrl = null),
                        outcomePresentation = PolymarketOutcomePresentation(
                            title = stringReference("AWY -1.5"),
                            accent = PolymarketOutcomeAccent.Error,
                        ),
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                        analyticsEvent = SOCCER_EVENT_PROPERTIES,
                    ),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN soccer match opened WHEN resumed repeatedly THEN EventScreenOpened is sent once`() = runTest {
        // Arrange
        val origin = PredictionsAnalytics.Origin.discovery(
            PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS),
        )
        val eventProps = PredictionsAnalytics.EventProperties(id = "child", slug = "match-slug", type = "soccer")
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(emptyList()).right()

        // Act
        val model = createModel(analyticsOrigin = origin, analyticsEvent = eventProps)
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
        model.onDestroy()
    }

    @Test
    fun `GIVEN redirected soccer match WHEN opened THEN EventScreenOpened is not duplicated`() = runTest {
        // Arrange
        coEvery { getEvent(any(), any(), any()) } returns soccerEvent(emptyList()).right()

        // Act
        val model = createModel(isAnalyticsOpenedReported = true)
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 0) {
            analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.EventScreenOpened::class))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN soccer match with category WHEN outcome clicked THEN both quick order and order route carry EventDetails origin and parent event properties`() =
        runTest {
            // Arrange
            val category = PredictionsAnalytics.Category.from(PolymarketCategoryIcon.SPORTS)
            val origin = PredictionsAnalytics.Origin.discovery(category)
            val card = soccerPickerCard()
            val match = soccerEvent(listOf(card))
            coEvery { getEvent(any(), any(), any()) } returns match.right()
            val market = card.markets.first()
            val outcome = market.outcomes.first()
            val target = PolymarketSoccerCardUM.Target(market.eventId, market.id, outcome.assetId)
            val fastModel = createModel(fastOrders = true, analyticsOrigin = origin)
            fastModel.onResume()
            runCurrent()

            // Act
            fastModel.onOutcomeClick(target)
            val quickOrder = quickOrders?.configuration?.order
            fastModel.onDestroy()

            val fullModel = createModel(fastOrders = false, analyticsOrigin = origin)
            fullModel.onResume()
            runCurrent()
            fullModel.onOutcomeClick(target)

            // Assert
            val expectedOrigin = PredictionsAnalytics.Origin.eventDetails(category)
            val expectedEvent = PredictionsAnalytics.EventProperties.from(match)
            assertThat(quickOrder?.orderOrigin).isEqualTo(expectedOrigin)
            assertThat(quickOrder?.analyticsEvent).isEqualTo(expectedEvent)
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = market.eventId,
                        marketId = market.id,
                        assetId = outcome.assetId,
                        market = market.withMatchIcon(),
                        outcomePresentation = PolymarketOutcomePresentation(
                            title = stringReference("AWY -1.5"),
                            accent = PolymarketOutcomeAccent.Error,
                        ),
                        orderOrigin = expectedOrigin,
                        analyticsEvent = expectedEvent,
                    ),
                )
            }
            fullModel.onDestroy()
        }

    private fun soccerGame(event: PolymarketSoccerEvent, ended: Boolean) = PolymarketSportsState.Game(
        gameId = requireNotNull(event.gameId), score = PolymarketSportsState.Score(2, 1),
        period = if (ended) "FT" else "2H", isLive = !ended, isEnded = ended,
        home = PolymarketSportsState.Team(event.teams[0], 0), away = PolymarketSportsState.Team(event.teams[1], 1),
        isStale = false,
    )

    private fun TestScope.createModel(
        enabled: Boolean = true,
        sport: PolymarketMatchSport = PolymarketMatchSport.SOCCER,
        fastOrders: Boolean = false,
        analyticsOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.Other,
        analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(
            id = "child",
            type = sport.value,
        ),
        isAnalyticsOpenedReported: Boolean = false,
        sports: Boolean = true,
    ): PolymarketSoccerModel = PolymarketSoccerModel(
        paramsContainer = MutableParamsContainer(
            PolymarketSoccerComponent.Params(
                eventId = "child",
                userWalletId = wallet,
                sport = sport,
                analyticsOrigin = analyticsOrigin,
                analyticsEvent = analyticsEvent,
                isAnalyticsOpenedReported = isAnalyticsOpenedReported,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        getEvent = getEvent,
        getMainEvent = getMainEvent,
        getPrices = getPrices,
        observeQuotes = observeQuotes,
        observeHeldPositions = observeHeldPositions,
        observeSports = observeSports,
        getHistory = getHistory,
        currentTimeProvider = { 1_790_000_000_000L + testScheduler.currentTime },
        router = router,
        messageSender = messages,
        regionAccess = region,
        urlOpener = urls,
        toggles = mockk {
            val isSoccer = sport == PolymarketMatchSport.SOCCER
            every { isPolymarketSoccerMatchEnabled } returns (enabled && isSoccer)
            every { isPolymarketAmericanFootballMatchEnabled } returns (enabled && !isSoccer)
            every { isPolymarketFastOrdersEnabled } returns fastOrders
            every { isPolymarketSportsEnabled } returns sports
        },
        analyticsEventHandler = analyticsEventHandler,
    ).also {
        model = it
        quickOrders = FakeSlotHost(it.quickOrderNavigation)
    }

    private fun content() = model!!.uiState.value as PolymarketSoccerUM.Content

    private fun PolymarketMarket.withMatchIcon() = copy(iconUrl = iconUrl ?: "match.png")

    private companion object {
        val HOME_POSITION = PolymarketPositionId(conditionId = "condition-left", assetId = "left-yes")
        val AWAY_SPREAD_POSITION = PolymarketPositionId(conditionId = "condition-p1", assetId = "p1-right")
        val HOME_PICK = PolymarketOutcomePresentation(
            title = stringReference("HOM"),
            accent = PolymarketOutcomeAccent.Info,
        )
        val SOCCER_EVENT_PROPERTIES = PredictionsAnalytics.EventProperties(
            id = "main",
            slug = "match",
            type = "soccer",
        )
    }
}