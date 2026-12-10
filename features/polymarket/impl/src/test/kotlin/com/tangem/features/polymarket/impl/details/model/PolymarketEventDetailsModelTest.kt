package com.tangem.features.polymarket.impl.details.model

import com.tangem.core.res.R
import kotlinx.coroutines.flow.MutableStateFlow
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
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.EventMessage
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketCategoryIcon
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.common.ui.chart.PolymarketProbabilityChart
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.positions.model.createHeldShares
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderConfig
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketHistoryToken
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketPricePoint
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketPriceHistoryUseCase
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.createPredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createSoccerMatchTeams
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.details.PolymarketEventDetailsComponent
import com.tangem.features.polymarket.impl.details.ui.state.PolymarketEventDetailsUM
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.onCompletion
import java.math.BigDecimal
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketEventDetailsModelTest {

    private val router: Router = mockk(relaxed = true)
    private val getEventUseCase: GetPolymarketEventUseCase = mockk()
    private val getPriceHistoryUseCase: GetPolymarketPriceHistoryUseCase = mockk()
    private val shareManager: ShareManager = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val heldPositions = MutableStateFlow(PolymarketHeldPositions())
    private val observeHeldPositions: ObservePolymarketHeldPositionsUseCase = mockk {
        every { this@mockk(any(), any()) } returns heldPositions
    }
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase = mockk {
        every { this@mockk(any()) } returns emptyFlow()
    }
    private var quickOrders: FakeSlotHost<PolymarketQuickOrderConfig>? = null

    private var model: PolymarketEventDetailsModel? = null

    @BeforeEach
    fun stubPriceHistory() {
        coEvery { getPriceHistoryUseCase(any(), any(), any()) } returns emptyMap()
    }

    @Test
    fun `GIVEN a displayed source WHEN refresh removes it THEN the source row disappears`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            createEvent().copy(resolutionSource = "https://www.binance.com/en/trade/BTC_USDT").right(),
            createEvent().copy(resolutionSource = null).right(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).resolutionSource).isNotNull()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).resolutionSource).isNull()
        model.onPause()
    }

    @Test
    fun `GIVEN an updated source WHEN tapped THEN opens the full current URL`() = runTest {
        // Arrange
        val latestUrl = "https://www.twitch.tv/ESLCS?lang=en#live"
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            createEvent().copy(resolutionSource = "https://example.com/old").right(),
            createEvent().copy(resolutionSource = latestUrl).right(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.onResume()
        runCurrent()

        // Act
        val content = model.uiState.value as PolymarketEventDetailsUM.Content
        content.onResolutionSourceClick(requireNotNull(content.resolutionSource?.url))

        // Assert
        assertThat(content.resolutionSource?.text).isEqualTo("twitch.tv")
        verify(exactly = 1) { urlOpener.openUrl(latestUrl) }
        verify(exactly = 0) { urlOpener.openUrl("https://example.com/old") }
        model.onPause()
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
    }

    @Test
    fun `GIVEN event loads WHEN model created THEN content shown`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { getEventUseCase(any(), eventId = "event-1") }
        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Content::class.java)
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).categoryLabel).isNull()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two toggle WHEN an event is shown THEN the chart and its history are loaded`(
        phaseTwoEnabled: Boolean,
    ) = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(this, phaseTwoEnabled = phaseTwoEnabled)

        // Act
        model.onResume()
        runCurrent()
        val isChartShown = model.chartState.value != null
        model.onDestroy()

        // Assert
        assertThat(isChartShown).isTrue()
        coVerify(exactly = 1) { getPriceHistoryUseCase(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a match without a screen of its own WHEN it is shown THEN its chart is shown`() = runTest {
        // Arrange
        val match = createEvent().copy(eventType = "basketball", gameId = "game-1", teams = createSoccerMatchTeams())
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns match.right()
        val model = createModel(this)

        // Act
        model.onResume()
        runCurrent()
        val isChartShown = model.chartState.value != null
        model.onDestroy()

        // Assert
        assertThat(isChartShown).isTrue()
        coVerify(exactly = 1) { getPriceHistoryUseCase(match, any(), any()) }
    }

    @Test
    fun `GIVEN a source category WHEN event details refresh THEN its label remains in the header`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            createEvent(title = "Original title").right(),
            createEvent(title = "Updated title").right(),
        )
        val model = createModel(testScope = this, categoryLabel = "Sport")
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        val content = model.uiState.value as PolymarketEventDetailsUM.Content
        assertThat(content.categoryLabel).isEqualTo(stringReference("Sport"))
        assertThat(content.title).isEqualTo(stringReference("Updated title"))
        model.onPause()
    }

    @Test
    fun `GIVEN initial load fails once WHEN two seconds pass THEN retry shows content without an error`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            PolymarketEventError.Network.left(),
            createEvent().right(),
        )
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        advanceTimeBy(RETRY_DELAY_MILLIS - 1)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEventUseCase(any(), eventId = "event-1") }
        assertThat(model.uiState.value).isEqualTo(PolymarketEventDetailsUM.Loading)

        advanceTimeBy(1)
        runCurrent()

        coVerify(exactly = 2) { getEventUseCase(any(), eventId = "event-1") }
        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Content::class.java)
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN initial load keeps failing WHEN silent retry fails THEN error is shown without further retries`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns PolymarketEventError.Network.left()
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        advanceTimeBy(RETRY_DELAY_MILLIS - 1)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEventUseCase(any(), eventId = "event-1") }
        assertThat(model.uiState.value).isEqualTo(PolymarketEventDetailsUM.Loading)

        advanceTimeBy(1)
        runCurrent()

        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Error::class.java)
        advanceUntilIdle()
        coVerify(exactly = 2) { getEventUseCase(any(), eventId = "event-1") }
        verify(exactly = 0) { messageSender.send(any()) }
    }

    @Test
    fun `GIVEN load and silent retry fail WHEN manual retry tapped THEN reload can retry silently to content`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            PolymarketEventError.Network.left(),
            PolymarketEventError.Network.left(),
            PolymarketEventError.Network.left(),
            createEvent().right(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        val error = model.uiState.value as PolymarketEventDetailsUM.Error
        error.onRetryClick()
        runCurrent()

        // Assert
        coVerify(exactly = 3) { getEventUseCase(any(), eventId = "event-1") }
        assertThat(model.uiState.value).isEqualTo(PolymarketEventDetailsUM.Loading)

        advanceTimeBy(RETRY_DELAY_MILLIS)
        runCurrent()

        coVerify(exactly = 4) { getEventUseCase(any(), eventId = "event-1") }
        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Content::class.java)
    }

    @Test
    fun `GIVEN initial retry is pending WHEN model destroyed THEN no second request is sent`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns PolymarketEventError.Network.left()
        val model = createModel(testScope = this)
        runCurrent()

        // Act
        model.onDestroy()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { getEventUseCase(any(), eventId = "event-1") }
    }

    @Test
    fun `WHEN back clicked THEN router pops`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onBackClick()

        // Assert
        verify { router.pop(any()) }
    }

    @Test
    fun `GIVEN content WHEN share clicked THEN event link shared`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value as PolymarketEventDetailsUM.Content).onShareClick()

        // Assert
        verify { shareManager.shareText(text = "https://polymarket.com/event/event-slug") }
    }

    @Test
    fun `GIVEN content WHEN outcome clicked THEN place prediction flow pushed`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value as PolymarketEventDetailsUM.Content)
            .activeMarkets.single()
            .outcomes.single()
            .onClick()
        advanceUntilIdle()

        // Assert
        verify {
            router.push(
                route = PolymarketRoute.PlacePrediction(
                    userWalletId = UserWalletId("011"),
                    eventId = "event-1",
                    marketId = "market-1",
                    assetId = "asset-1",
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(createEvent()),
                ),
                onComplete = any(),
            )
        }
    }

    @Test
    fun `GIVEN a live event and fast orders WHEN outcome clicked THEN the quick order opens`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createLiveEvent().right()
        val model = createModel(testScope = this, sportsEnabled = true, fastOrdersEnabled = true)
        advanceUntilIdle()

        // Act
        model.market().outcomes.single().onClick()

        // Assert
        assertThat(quickOrders?.configuration).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Buy(
                    userWalletId = UserWalletId("011"),
                    eventId = "event-1",
                    marketId = "market-1",
                    assetId = "asset-1",
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(createLiveEvent()),
                ),
                eventTitle = "Market question",
                windowEndMillis = null,
            ),
        )
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
    }

    @Test
    fun `GIVEN a live event and fast orders off WHEN outcome clicked THEN the order screen opens`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createLiveEvent().right()
        val model = createModel(testScope = this, sportsEnabled = true, fastOrdersEnabled = false)
        advanceUntilIdle()

        // Act
        model.market().outcomes.single().onClick()

        // Assert
        verify {
            router.push(
                route = PolymarketRoute.PlacePrediction(
                    userWalletId = UserWalletId("011"),
                    eventId = "event-1",
                    marketId = "market-1",
                    assetId = "asset-1",
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(createLiveEvent()),
                ),
                onComplete = any(),
            )
        }
        assertThat(quickOrders?.configuration).isNull()
    }

    @Test
    fun `GIVEN fast orders on and a held live outcome WHEN cashed out THEN the quick sale opens`() = runTest {
        // Arrange
        holdLiveOutcome()
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createLiveEvent().right()
        val model = createModel(testScope = this, sportsEnabled = true, fastOrdersEnabled = true)
        advanceUntilIdle()
        model.onResume()
        runCurrent()
        val content = model.uiState.value as PolymarketEventDetailsUM.Content

        // Act
        content.onCashOutClick(content.activeMarkets.single().bets.single())

        // Assert
        assertThat(quickOrders?.configuration).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Sell(
                    userWalletId = UserWalletId("011"),
                    positionId = LIVE_POSITION,
                    marketId = "market-1",
                    orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(createLiveEvent()),
                ),
                eventTitle = "Market question",
                windowEndMillis = null,
            ),
        )
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        model.onPause()
    }

    @Test
    fun `GIVEN a held live bet whose sale is confirming WHEN cashed out THEN nothing opens`() = runTest {
        // Arrange
        holdLiveOutcome()
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createLiveEvent().right()
        val model = createModel(testScope = this, sportsEnabled = true, fastOrdersEnabled = true)
        advanceUntilIdle()
        model.onResume()
        runCurrent()
        val content = model.uiState.value as PolymarketEventDetailsUM.Content
        val shownBet = content.activeMarkets.single().bets.single()
        heldPositions.value = heldPositions.value.copy(pendingIds = setOf(LIVE_POSITION))
        runCurrent()

        // Act
        content.onCashOutClick(shownBet)

        // Assert
        assertThat(quickOrders?.configuration).isNull()
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a live event with a held bet WHEN a refresh ends it THEN bets clear and outcome opens order screen`() =
        runTest {
            // Arrange
            holdLiveOutcome()
            coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
                createLiveEvent().right(),
                createLiveEvent().copy(isLive = false).right(),
            )
            val model = createModel(testScope = this, sportsEnabled = true, fastOrdersEnabled = true)
            model.onResume()
            runCurrent()
            assertThat(model.market().bets).isNotEmpty()

            // Act
            advanceTimeBy(POLL_INTERVAL_MILLIS)
            runCurrent()
            model.market().outcomes.single().onClick()

            // Assert
            assertThat(model.market().bets).isEmpty()
            assertThat(quickOrders?.configuration).isNull()
            verify(exactly = 1) {
                router.push(
                    route = PolymarketRoute.PlacePrediction(
                        userWalletId = UserWalletId("011"),
                        eventId = "event-1",
                        marketId = "market-1",
                        assetId = "asset-1",
                        analyticsEvent = PredictionsAnalytics.EventProperties.from(createLiveEvent()),
                    ),
                    onComplete = any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a held outcome of a live event WHEN resumed THEN it is marked AND its bet is shown`() =
        runTest {
            // Arrange
            holdLiveOutcome()
            coEvery { getEventUseCase(any(), eventId = "event-1") } returns createLiveEvent().right()
            val model = createModel(testScope = this, sportsEnabled = true)
            advanceUntilIdle()

            // Act
            model.onResume()
            runCurrent()

            // Assert
            assertThat(model.market().outcomes.single().hasPrediction).isTrue()
            assertThat(model.market().bets.map { it.assetId to it.isCashOutEnabled }).containsExactly("asset-1" to true)
            model.onPause()
        }

    @Test
    fun `GIVEN fast orders off and a held live outcome WHEN cashed out THEN the sale screen opens`() = runTest {
        // Arrange
        holdLiveOutcome()
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createLiveEvent().right()
        val model = createModel(testScope = this, sportsEnabled = true)
        advanceUntilIdle()
        model.onResume()
        runCurrent()
        val content = model.uiState.value as PolymarketEventDetailsUM.Content

        // Act
        content.onCashOutClick(content.activeMarkets.single().bets.single())

        // Assert
        verify {
            router.push(
                route = PolymarketRoute.ClosePosition(
                    userWalletId = UserWalletId("011"),
                    positionId = LIVE_POSITION,
                    marketId = "market-1",
                    orderOrigin = PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(createLiveEvent()),
                ),
                onComplete = any(),
            )
        }
        model.onPause()
    }

    @ParameterizedTest
    @CsvSource("false, true", "true, false")
    fun `GIVEN sports off or not live WHEN resumed THEN no positions AND the order screen opens`(
        sportsEnabled: Boolean,
        isLive: Boolean,
    ) = runTest {
        // Arrange
        holdLiveOutcome()
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createLiveEvent().copy(isLive = isLive).right()
        val model = createModel(testScope = this, sportsEnabled = sportsEnabled, fastOrdersEnabled = true)
        advanceUntilIdle()
        model.onResume()
        runCurrent()

        // Act
        model.market().outcomes.single().onClick()

        // Assert
        verify(exactly = 0) { observeHeldPositions(any(), any()) }
        assertThat(model.market().bets).isEmpty()
        assertThat(quickOrders?.configuration).isNull()
        verify { router.push(route = any<PolymarketRoute.PlacePrediction>(), onComplete = any()) }
        model.onPause()
    }

    @Test
    fun `GIVEN a blocked region WHEN outcome clicked THEN the restriction is explained AND no order opens`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this, regionAccess = createPredictionRegionAccess(isBlocked = true))
        advanceUntilIdle()
        val message = slot<EventMessage>()
        every { messageSender.send(capture(message)) } returns Unit

        // Act
        (model.uiState.value as PolymarketEventDetailsUM.Content)
            .activeMarkets.single()
            .outcomes.single()
            .onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(route = any<PolymarketRoute.PlacePrediction>(), onComplete = any()) }
        assertThat((message.captured as ModalMessage).messageModalUM.content)
            .isEqualTo(regionRestrictionsMessage().messageModalUM.content)
    }

    @Test
    fun `GIVEN content WHEN closed markets clicked THEN section toggles`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value as PolymarketEventDetailsUM.Content).onClosedMarketsClick()

        // Assert
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).isClosedMarketsExpanded).isTrue()
    }

    @Test
    fun `GIVEN content WHEN read more clicked THEN description expands`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value as PolymarketEventDetailsUM.Content).onReadMoreClick()

        // Assert
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).isDescriptionExpanded).isTrue()
    }

    @Test
    fun `GIVEN content shown WHEN screen resumed THEN the event is refreshed at once`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            createEvent().right(),
            createEvent(title = "Fresh title").right(),
        )
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        runCurrent()

        // Assert
        coVerify(exactly = 2) { getEventUseCase(any(), eventId = "event-1") }
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).title)
            .isEqualTo(stringReference("Fresh title"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN screen resumed WHEN the poll interval passes THEN the event is requested again`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        coVerify(exactly = 3) { getEventUseCase(any(), eventId = "event-1") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN screen paused WHEN the poll interval passes THEN the event is not requested`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        model.onResume()
        runCurrent()

        // Act
        model.onPause()
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getEventUseCase(any(), eventId = "event-1") }
        model.onDestroy()
    }

    @Test
    fun `GIVEN load failed WHEN screen resumed THEN the event is not polled`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns PolymarketEventError.Network.left()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.onResume()
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        coVerify(exactly = 2) { getEventUseCase(any(), eventId = "event-1") }
        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Error::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN a refresh fails once WHEN the retry delay passes THEN it is retried silently`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            createEvent().right(),
            PolymarketEventError.Network.left(),
            createEvent(title = "Fresh title").right(),
        )
        val model = createModel(testScope = this)
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(POLL_INTERVAL_MILLIS + RETRY_DELAY_MILLIS)
        runCurrent()

        // Assert
        coVerify(exactly = 3) { getEventUseCase(any(), eventId = "event-1") }
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).title)
            .isEqualTo(stringReference("Fresh title"))
        verify(exactly = 0) { messageSender.send(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN refreshes keep failing WHEN polled THEN the last event stays and outdated is reported once`() =
        runTest {
            // Arrange
            coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
                createEvent().right(),
                PolymarketEventError.Network.left(),
            )
            val model = createModel(testScope = this)
            model.onResume()
            runCurrent()

            // Act
            repeat(times = 2) {
                advanceTimeBy(POLL_INTERVAL_MILLIS + RETRY_DELAY_MILLIS)
                runCurrent()
            }

            // Assert
            coVerify(exactly = 5) { getEventUseCase(any(), eventId = "event-1") }
            assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).title)
                .isEqualTo(stringReference("Event title"))
            verify(exactly = 1) {
                messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a refresh succeeded after failures WHEN it fails again THEN outdated is reported again`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returnsMany listOf(
            createEvent().right(),
            PolymarketEventError.Network.left(),
            PolymarketEventError.Network.left(),
            createEvent().right(),
            PolymarketEventError.Network.left(),
        )
        val model = createModel(testScope = this)
        model.onResume()
        runCurrent()

        // Act
        repeat(times = 3) {
            advanceTimeBy(POLL_INTERVAL_MILLIS + RETRY_DELAY_MILLIS)
            runCurrent()
        }

        // Assert
        verify(exactly = 2) {
            messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN closed markets unfolded WHEN the event is refreshed THEN the fold stays open`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = "event-1") } returns createEvent().right()
        val model = createModel(testScope = this)
        model.onResume()
        runCurrent()
        (model.uiState.value as PolymarketEventDetailsUM.Content).onClosedMarketsClick()

        // Act
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        coVerify(exactly = 2) { getEventUseCase(any(), eventId = "event-1") }
        assertThat((model.uiState.value as PolymarketEventDetailsUM.Content).isClosedMarketsExpanded).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN unknown soccer match WHEN loaded while paused THEN redirect waits for resume and preserves route context`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createSoccerMatch().right()
        val model = createModel(this, soccerMatchEnabled = true)
        runCurrent()
        verify(exactly = 0) { router.navigate(any(), any()) }
        val transform = slot<(List<Route>) -> List<Route>>()
        every { router.navigate(capture(transform), any()) } returns Unit
        val original = PolymarketRoute.EventDetails("event-1", UserWalletId("011"), "market", "token", "Sports")

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(transform.captured(listOf(original))).containsExactly(
            original.copy(
                isAnalyticsOpenedReported = true,
                kind = PolymarketEventKind.Match(PolymarketMatchSport.SOCCER),
            ),
        )
        advanceTimeBy(30_000)
        runCurrent()
        coVerify(exactly = 1) { getEventUseCase(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN delayed soccer redirect WHEN another screen is on top THEN stack is unchanged`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createSoccerMatch().right()
        val transform = slot<(List<Route>) -> List<Route>>()
        every { router.navigate(capture(transform), any()) } returns Unit
        val model = createModel(this, soccerMatchEnabled = true)
        model.onResume()
        runCurrent()
        val order = PolymarketRoute.PlacePrediction(UserWalletId("011"), "event-1", "market", "token")
        val otherWallet = PolymarketRoute.EventDetails("event-1", UserWalletId("022"))
        val otherEvent = PolymarketRoute.EventDetails("event-2", UserWalletId("011"))

        // Act & Assert
        assertThat(transform.captured(listOf(order))).containsExactly(order)
        assertThat(transform.captured(listOf(otherWallet))).containsExactly(otherWallet)
        assertThat(transform.captured(listOf(otherEvent))).containsExactly(otherEvent)
        model.onDestroy()
    }

    @Test
    fun `GIVEN the soccer match toggle off and phase two on WHEN a match is loaded THEN generic content is retained`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createSoccerMatch().right()
        val model = createModel(this, phaseTwoEnabled = true, soccerMatchEnabled = false)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Content::class.java)
        verify(exactly = 0) { router.navigate(any(), any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @CsvSource("soccer,,false,false", "soccer,event,true,false", "american_football,,true,false")
    fun `GIVEN no match to move to WHEN loaded THEN the event stays on this screen`(
        eventType: String,
        routeKind: String?,
        hasTeams: Boolean,
        isAmericanFootballOn: Boolean,
    ) = runTest {
        // Arrange
        val event = createEvent().copy(eventType = eventType, teams = createSoccerMatchTeams().takeIf { hasTeams })
        coEvery { getEventUseCase(any(), any()) } returns event.right()
        val model = createModel(
            this,
            soccerMatchEnabled = true,
            americanFootballMatchEnabled = isAmericanFootballOn,
            kind = PolymarketEventKind.Event.takeIf { routeKind == "event" },
        )

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Content::class.java)
        verify(exactly = 0) { router.navigate(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN Up or Down event loaded WHEN resumed THEN its own screen replaces this one on the same route`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createCryptoEvent(index = 1).right()
        val transform = slot<(List<Route>) -> List<Route>>()
        every { router.navigate(capture(transform), any()) } returns Unit
        val model = createModel(this, cryptoUpDownEnabled = true)
        val original = PolymarketRoute.EventDetails("event-1", UserWalletId("011"), categoryLabel = "Crypto")

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(transform.captured(listOf(original))).containsExactly(
            original.copy(isAnalyticsOpenedReported = true, isCryptoUpDown = true),
        )
        advanceTimeBy(30_000)
        runCurrent()
        coVerify(exactly = 1) { getEventUseCase(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN both toggles on WHEN a soccer event is loaded THEN the soccer screen takes it`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createSoccerMatch().right()
        val transform = slot<(List<Route>) -> List<Route>>()
        every { router.navigate(capture(transform), any()) } returns Unit
        val model = createModel(this, soccerMatchEnabled = true, cryptoUpDownEnabled = true)
        val original = PolymarketRoute.EventDetails("event-1", UserWalletId("011"))

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(transform.captured(listOf(original))).containsExactly(
            original.copy(
                isAnalyticsOpenedReported = true,
                kind = PolymarketEventKind.Match(PolymarketMatchSport.SOCCER),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN Up or Down toggle off WHEN such an event is loaded THEN it stays on this screen`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createCryptoEvent(index = 1).right()
        val model = createModel(this, cryptoUpDownEnabled = false)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(PolymarketEventDetailsUM.Content::class.java)
        verify(exactly = 0) { router.navigate(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN american football match and its toggle alone WHEN loaded THEN it moves to the match screen`() = runTest {
        // Arrange
        val event = createEvent().copy(eventType = "american_football", teams = createSoccerMatchTeams())
        coEvery { getEventUseCase(any(), any()) } returns event.right()
        val transform = slot<(List<Route>) -> List<Route>>()
        every { router.navigate(capture(transform), any()) } returns Unit
        val model = createModel(this, soccerMatchEnabled = false, americanFootballMatchEnabled = true)
        val original = PolymarketRoute.EventDetails("event-1", UserWalletId("011"))

        // Act
        model.onResume()
        runCurrent()

        // Assert
        assertThat(transform.captured(listOf(original))).containsExactly(
            original.copy(
                isAnalyticsOpenedReported = true,
                kind = PolymarketEventKind.Match(PolymarketMatchSport.AMERICAN_FOOTBALL),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN event details opened WHEN resumed and retried THEN EventScreenOpened is sent once`() = runTest {
        // Arrange
        val origin = PredictionsAnalytics.Origin.discovery(
            PredictionsAnalytics.Category.from(PolymarketCategoryIcon.POLITICS),
        )
        val eventProps = PredictionsAnalytics.EventProperties(id = "event-1", slug = "event-slug", type = "politics")
        coEvery { getEventUseCase(any(), any()) } returns createEvent().right()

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
        model.onDestroy()
    }

    @Test
    fun `GIVEN redirected event details WHEN opened THEN EventScreenOpened is not duplicated`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createEvent().right()

        // Act
        val model = createModel(this, isAnalyticsOpenedReported = true)
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 0) {
            analyticsEventHandler.send(ofType(PredictionsAnalyticsEvent.EventScreenOpened::class))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN event details with category WHEN outcome clicked THEN place prediction receives EventDetails origin and event properties`() =
        runTest {
            // Arrange
            val category = PredictionsAnalytics.Category.from(PolymarketCategoryIcon.CRYPTO)
            val loaded = createEvent()
            coEvery { getEventUseCase(any(), any()) } returns loaded.right()
            val model = createModel(this, analyticsOrigin = PredictionsAnalytics.Origin.discovery(category))
            model.onResume()
            runCurrent()
            val content = model.uiState.value as PolymarketEventDetailsUM.Content

            // Act
            content.activeMarkets.single().outcomes.single().onClick()

            // Assert
            verify(exactly = 1) {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = UserWalletId("011"),
                        eventId = "event-1",
                        marketId = "market-1",
                        assetId = "asset-1",
                        orderOrigin = PredictionsAnalytics.Origin.eventDetails(category),
                        analyticsEvent = PredictionsAnalytics.EventProperties.from(loaded),
                    ),
                    any(),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN live event with sports enabled WHEN quotes arrive THEN outcome price updates and stale falls back to REST`() =
        runTest {
            // Arrange
            val quotesFlow = MutableStateFlow<Map<String, PolymarketLiveQuote>>(emptyMap())
            every { observeQuotes(setOf("asset-1")) } returns quotesFlow
            coEvery { getEventUseCase(any(), any()) } returns createLiveEvent(restPrice = BigDecimal("0.50")).right()
            val model = createModel(testScope = this, sportsEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            quotesFlow.value = mapOf(
                "asset-1" to PolymarketLiveQuote(
                    assetId = "asset-1",
                    bestBid = BigDecimal("0.60"),
                    bestAsk = BigDecimal("0.64"),
                    lastTradePrice = null,
                    updatedAtMillis = 1L,
                    status = PolymarketLiveQuote.Status.LIVE,
                ),
            )
            advanceTimeBy(QUOTE_SAMPLE_MILLIS)
            runCurrent()
            val livePrice = model.market().outcomes.single().price

            quotesFlow.value = mapOf(
                "asset-1" to PolymarketLiveQuote(
                    assetId = "asset-1",
                    bestBid = BigDecimal("0.60"),
                    bestAsk = BigDecimal("0.64"),
                    lastTradePrice = null,
                    updatedAtMillis = 1L,
                    status = PolymarketLiveQuote.Status.STALE,
                ),
            )
            advanceTimeBy(QUOTE_SAMPLE_MILLIS)
            runCurrent()

            // Assert
            assertThat(livePrice).isEqualTo(stringReference("64¢"))
            assertThat(model.market().outcomes.single().price).isEqualTo(stringReference("50¢"))
            verify(exactly = 1) { observeQuotes(setOf("asset-1")) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN live event WHEN paused and resumed THEN unsubscribes on pause and restores quotes on resume`() =
        runTest {
            // Arrange
            var cancelledCount = 0
            val quotesFlow = MutableStateFlow(
                mapOf(
                    "asset-1" to PolymarketLiveQuote(
                        assetId = "asset-1",
                        bestBid = BigDecimal("0.70"),
                        bestAsk = BigDecimal("0.72"),
                        lastTradePrice = null,
                        updatedAtMillis = 1L,
                        status = PolymarketLiveQuote.Status.LIVE,
                    ),
                ),
            )
            every { observeQuotes(setOf("asset-1")) } returns quotesFlow.onCompletion { cancelledCount++ }
            coEvery { getEventUseCase(any(), any()) } returns createLiveEvent(restPrice = BigDecimal("0.50")).right()
            val model = createModel(testScope = this, sportsEnabled = true)
            model.onResume()
            advanceTimeBy(QUOTE_SAMPLE_MILLIS)
            runCurrent()
            assertThat(model.market().outcomes.single().price).isEqualTo(stringReference("72¢"))

            // Act
            model.onPause()
            runCurrent()
            val pausedPrice = model.market().outcomes.single().price
            model.onResume()
            advanceTimeBy(QUOTE_SAMPLE_MILLIS)
            runCurrent()

            // Assert
            assertThat(cancelledCount).isEqualTo(1)
            assertThat(pausedPrice).isEqualTo(stringReference("50¢"))
            assertThat(model.market().outcomes.single().price).isEqualTo(stringReference("72¢"))
            verify(exactly = 2) { observeQuotes(setOf("asset-1")) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN live event WHEN REST poll keeps same tradable assets THEN quotes subscription is not restarted`() =
        runTest {
            // Arrange
            val quotesFlow = MutableStateFlow<Map<String, PolymarketLiveQuote>>(emptyMap())
            every { observeQuotes(setOf("asset-1")) } returns quotesFlow
            coEvery { getEventUseCase(any(), any()) } returns createLiveEvent(restPrice = BigDecimal("0.50")).right()
            val model = createModel(testScope = this, sportsEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            advanceTimeBy(POLL_INTERVAL_MILLIS)
            runCurrent()

            // Assert
            verify(exactly = 1) { observeQuotes(setOf("asset-1")) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN live event WHEN REST refresh marks it ended THEN quotes stop and REST price is shown`() = runTest {
        // Arrange
        var isCancelled = false
        val quotesFlow = MutableStateFlow(
            mapOf(
                "asset-1" to PolymarketLiveQuote(
                    assetId = "asset-1",
                    bestBid = BigDecimal("0.80"),
                    bestAsk = BigDecimal("0.83"),
                    lastTradePrice = null,
                    updatedAtMillis = 1L,
                    status = PolymarketLiveQuote.Status.LIVE,
                ),
            ),
        )
        every { observeQuotes(setOf("asset-1")) } returns quotesFlow.onCompletion { isCancelled = true }
        coEvery { getEventUseCase(any(), any()) } returnsMany listOf(
            createLiveEvent(restPrice = BigDecimal("0.50")).right(),
            createLiveEvent(restPrice = BigDecimal("0.50")).copy(isEnded = true).right(),
        )
        val model = createModel(testScope = this, sportsEnabled = true)
        model.onResume()
        advanceTimeBy(QUOTE_SAMPLE_MILLIS)
        runCurrent()
        assertThat(model.market().outcomes.single().price).isEqualTo(stringReference("83¢"))

        // Act
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        assertThat(isCancelled).isTrue()
        assertThat(model.market().outcomes.single().price).isEqualTo(stringReference("50¢"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN live soccer match redirected to own screen WHEN loaded THEN quotes are not observed`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createSoccerMatch().copy(isLive = true).right()
        val model = createModel(testScope = this, sportsEnabled = true, soccerMatchEnabled = true)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 0) { observeQuotes(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN live event WHEN paused before load finishes THEN quotes are not observed`() = runTest {
        // Arrange
        val deferred = CompletableDeferred<PolymarketEvent>()
        coEvery { getEventUseCase(any(), any()) } coAnswers { deferred.await().right() }
        val model = createModel(testScope = this, sportsEnabled = true)
        model.onResume()
        runCurrent()

        // Act
        model.onPause()
        deferred.complete(createLiveEvent(restPrice = BigDecimal("0.50")))
        runCurrent()

        // Assert
        verify(exactly = 0) { observeQuotes(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN live event WHEN REST refresh closes one market THEN quotes switch to remaining tradable assets`() =
        runTest {
            // Arrange
            val market1 = createPolymarketMarket(
                id = "m1",
                eventId = "event-1",
                outcomes = listOf(createPolymarketOutcome(assetId = "a1", probability = BigDecimal("0.40"))),
            )
            val market2 = createPolymarketMarket(
                id = "m2",
                eventId = "event-1",
                outcomes = listOf(createPolymarketOutcome(assetId = "a2", probability = BigDecimal("0.60"))),
            )
            val twoMarkets = createPolymarketEvent(isLive = true, markets = listOf(market1, market2))
            val oneClosed = twoMarkets.copy(markets = listOf(market1, market2.copy(status = PolymarketStatus.CLOSED)))
            val reducedQuotes = MutableStateFlow(
                mapOf(
                    "a1" to PolymarketLiveQuote(
                        assetId = "a1",
                        bestBid = BigDecimal("0.45"),
                        bestAsk = BigDecimal("0.47"),
                        lastTradePrice = null,
                        updatedAtMillis = 2L,
                        status = PolymarketLiveQuote.Status.LIVE,
                    ),
                ),
            )
            every { observeQuotes(setOf("a1", "a2")) } returns MutableStateFlow(emptyMap())
            every { observeQuotes(setOf("a1")) } returns reducedQuotes
            coEvery { getEventUseCase(any(), any()) } returnsMany listOf(twoMarkets.right(), oneClosed.right())
            val model = createModel(testScope = this, sportsEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            advanceTimeBy(POLL_INTERVAL_MILLIS)
            advanceTimeBy(QUOTE_SAMPLE_MILLIS)
            runCurrent()

            // Assert
            verify(exactly = 1) { observeQuotes(setOf("a1", "a2")) }
            verify(exactly = 1) { observeQuotes(setOf("a1")) }
            assertThat(model.market().outcomes.single().price).isEqualTo(stringReference("47¢"))
            model.onDestroy()
        }

    @Test
    fun `GIVEN live crypto window event with crypto toggle off WHEN resumed THEN quotes are not observed`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createCryptoEvent(index = 0).copy(isLive = true).right()
        val model = createModel(testScope = this, sportsEnabled = true, cryptoUpDownEnabled = false)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 0) { observeQuotes(any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @CsvSource("false, true", "true, false")
    fun `GIVEN non live event or sports disabled WHEN resumed THEN quotes are not observed`(
        isLive: Boolean,
        isSportsEnabled: Boolean,
    ) = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), any()) } returns createEvent().copy(isLive = isLive).right()
        val model = createModel(testScope = this, sportsEnabled = isSportsEnabled)

        // Act
        model.onResume()
        runCurrent()

        // Assert
        verify(exactly = 0) { observeQuotes(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN live event with chart WHEN WS quote arrives THEN button uses bestAsk and chart tail uses midpoint`() =
        runTest {
            // Arrange
            val now = 1_790_000_000_000L
            advanceTimeBy(now)
            val history = listOf(
                PolymarketPricePoint(now - 120_000L, BigDecimal("0.40")),
                PolymarketPricePoint(now - 60_000L, BigDecimal("0.50")),
            )
            coEvery { getPriceHistoryUseCase(any(), any(), any()) } coAnswers {
                secondArg<Set<PolymarketHistoryToken>>().associateWith { history.right() }
            }
            val quotesFlow = MutableStateFlow<Map<String, PolymarketLiveQuote>>(emptyMap())
            every { observeQuotes(setOf("asset-1")) } returns quotesFlow
            coEvery { getEventUseCase(any(), any()) } returns createLiveEvent(restPrice = BigDecimal("0.50")).right()
            val model = createModel(testScope = this, sportsEnabled = true)
            model.onResume()
            runCurrent()

            // Act
            advanceTimeBy(5_000L)
            quotesFlow.value = mapOf(
                "asset-1" to PolymarketLiveQuote(
                    assetId = "asset-1",
                    bestBid = BigDecimal("0.60"),
                    bestAsk = BigDecimal("0.64"),
                    lastTradePrice = BigDecimal("0.90"),
                    updatedAtMillis = now + 5_000L,
                    status = PolymarketLiveQuote.Status.LIVE,
                ),
            )
            advanceTimeBy(QUOTE_SAMPLE_MILLIS)
            runCurrent()

            // Assert
            val chart = model.chartState.value?.chart as PolymarketProbabilityChart.State.Content
            assertThat(model.market().outcomes.single().price).isEqualTo(stringReference("64¢"))
            assertThat(chart.series.single().points.last())
                .isEqualTo(PolymarketProbabilityChart.Point(now + 5_000L, 0.62))
            coVerify(exactly = 1) { getEventUseCase(any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN live event with sports disabled WHEN loaded THEN chart uses REST without observing quotes`() = runTest {
        // Arrange
        val now = 1_790_000_000_000L
        advanceTimeBy(now)
        val history = listOf(
            PolymarketPricePoint(now - 120_000L, BigDecimal("0.40")),
            PolymarketPricePoint(now - 60_000L, BigDecimal("0.50")),
        )
        coEvery { getPriceHistoryUseCase(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { history.right() }
        }
        coEvery { getEventUseCase(any(), any()) } returnsMany listOf(
            createLiveEvent(restPrice = BigDecimal("0.50")).right(),
            createLiveEvent(restPrice = BigDecimal("0.58")).right(),
        )
        val model = createModel(testScope = this, sportsEnabled = false)
        model.onResume()
        runCurrent()

        // Act
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        val chart = model.chartState.value?.chart as PolymarketProbabilityChart.State.Content
        assertThat(chart.series.single().points.last())
            .isEqualTo(PolymarketProbabilityChart.Point(now + POLL_INTERVAL_MILLIS, 0.58))
        verify(exactly = 0) { observeQuotes(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN live event with chart WHEN paused THEN WS quotes do not advance chart until resumed`() = runTest {
        // Arrange
        val now = 1_790_000_000_000L
        advanceTimeBy(now)
        val history = listOf(
            PolymarketPricePoint(now - 120_000L, BigDecimal("0.40")),
            PolymarketPricePoint(now - 60_000L, BigDecimal("0.50")),
        )
        coEvery { getPriceHistoryUseCase(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { history.right() }
        }
        val quotesFlow = MutableStateFlow<Map<String, PolymarketLiveQuote>>(emptyMap())
        every { observeQuotes(setOf("asset-1")) } returns quotesFlow
        coEvery { getEventUseCase(any(), any()) } returns createLiveEvent(restPrice = BigDecimal("0.50")).right()
        val model = createModel(testScope = this, sportsEnabled = true)
        model.onResume()
        runCurrent()
        val beforePause = (model.chartState.value?.chart as PolymarketProbabilityChart.State.Content)
            .series.single().points

        // Act
        model.onPause()
        advanceTimeBy(5_000L)
        quotesFlow.value = mapOf(
            "asset-1" to PolymarketLiveQuote(
                assetId = "asset-1",
                bestBid = BigDecimal("0.70"),
                bestAsk = BigDecimal("0.74"),
                lastTradePrice = null,
                updatedAtMillis = now + 5_000L,
                status = PolymarketLiveQuote.Status.LIVE,
            ),
        )
        advanceTimeBy(QUOTE_SAMPLE_MILLIS)
        runCurrent()

        // Assert
        val whilePaused = (model.chartState.value?.chart as PolymarketProbabilityChart.State.Content)
            .series.single().points
        assertThat(whilePaused).isEqualTo(beforePause)
        model.onDestroy()
    }

    @Test
    fun `GIVEN live event with chart WHEN REST refresh marks it ended THEN chart stops streaming live tail`() = runTest {
        // Arrange
        val now = 1_790_000_000_000L
        advanceTimeBy(now)
        val history = listOf(
            PolymarketPricePoint(now - 120_000L, BigDecimal("0.40")),
            PolymarketPricePoint(now - 60_000L, BigDecimal("0.50")),
        )
        coEvery { getPriceHistoryUseCase(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { history.right() }
        }
        val quotesFlow = MutableStateFlow(
            mapOf(
                "asset-1" to PolymarketLiveQuote(
                    assetId = "asset-1",
                    bestBid = BigDecimal("0.60"),
                    bestAsk = BigDecimal("0.64"),
                    lastTradePrice = null,
                    updatedAtMillis = now + 1_000L,
                    status = PolymarketLiveQuote.Status.LIVE,
                ),
            ),
        )
        every { observeQuotes(setOf("asset-1")) } returns quotesFlow
        coEvery { getEventUseCase(any(), any()) } returnsMany listOf(
            createLiveEvent(restPrice = BigDecimal("0.50")).right(),
            createLiveEvent(restPrice = BigDecimal("0.50")).copy(isEnded = true).right(),
        )
        val model = createModel(testScope = this, sportsEnabled = true)
        model.onResume()
        advanceTimeBy(1_000L + QUOTE_SAMPLE_MILLIS)
        runCurrent()
        val beforeEnd = (model.chartState.value?.chart as PolymarketProbabilityChart.State.Content)
            .series.single().points

        // Act
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        val endedChart = model.chartState.value?.chart as PolymarketProbabilityChart.State.Content
        assertThat(model.chartState.value?.content?.isLive).isFalse()
        assertThat(endedChart.latestMarker).isEqualTo(PolymarketProbabilityChart.LatestMarker.Still)
        assertThat(endedChart.series.single().points).isEqualTo(beforeEnd)
        model.onDestroy()
    }

    private fun createModel(
        testScope: TestScope,
        regionAccess: PredictionRegionAccess = createPredictionRegionAccess(),
        categoryLabel: String? = null,
        analyticsOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.Other,
        analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(id = "event-1"),
        isAnalyticsOpenedReported: Boolean = false,
        phaseTwoEnabled: Boolean = false,
        soccerMatchEnabled: Boolean = phaseTwoEnabled,
        americanFootballMatchEnabled: Boolean = false,
        kind: PolymarketEventKind? = null,
        cryptoUpDownEnabled: Boolean = false,
        sportsEnabled: Boolean = false,
        fastOrdersEnabled: Boolean = false,
    ): PolymarketEventDetailsModel {
        return PolymarketEventDetailsModel(
            paramsContainer = MutableParamsContainer(
                value = PolymarketEventDetailsComponent.Params(
                    eventId = "event-1",
                    userWalletId = UserWalletId("011"),
                    categoryLabel = categoryLabel,
                    analyticsOrigin = analyticsOrigin,
                    analyticsEvent = analyticsEvent,
                    isAnalyticsOpenedReported = isAnalyticsOpenedReported,
                    kind = kind,
                ),
            ),
            router = router,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            getPolymarketEventUseCase = getEventUseCase,
            shareManager = shareManager,
            messageSender = messageSender,
            regionAccess = regionAccess,
            urlOpener = urlOpener,
            polymarketFeatureToggles = mockk {
                every { isPolymarketPhaseTwoEnabled } returns phaseTwoEnabled
                every { isPolymarketSoccerMatchEnabled } returns soccerMatchEnabled
                every { isPolymarketAmericanFootballMatchEnabled } returns americanFootballMatchEnabled
                every { isPolymarketCryptoUpDownEnabled } returns cryptoUpDownEnabled
                every { isPolymarketSportsEnabled } returns sportsEnabled
                every { isPolymarketFastOrdersEnabled } returns fastOrdersEnabled
            },
            getPriceHistoryUseCase = getPriceHistoryUseCase,
            currentTimeProvider = { testScope.testScheduler.currentTime },
            analyticsEventHandler = analyticsEventHandler,
            observeHeldPositions = observeHeldPositions,
            observeQuotes = observeQuotes,
        ).also {
            model = it
            quickOrders = FakeSlotHost(it.quickOrderNavigation)
        }
    }

    private fun createEvent(title: String = "Event title"): PolymarketEvent = createPolymarketEvent(title = title)

    private fun createLiveEvent(restPrice: BigDecimal? = null): PolymarketEvent = createPolymarketEvent(
        isLive = true,
        markets = listOf(
            createPolymarketMarket(
                eventId = "event-1",
                conditionId = "condition",
                outcomes = listOf(createPolymarketOutcome(assetId = "asset-1", probability = restPrice)),
            ),
        ),
    )

    private fun holdLiveOutcome() {
        heldPositions.value = PolymarketHeldPositions(
            shares = mapOf(LIVE_POSITION to createHeldShares(LIVE_POSITION)),
        )
    }

    private fun PolymarketEventDetailsModel.market() =
        (uiState.value as PolymarketEventDetailsUM.Content).activeMarkets.single()

    private fun createSoccerMatch(): PolymarketEvent =
        createEvent().copy(eventType = "soccer", teams = createSoccerMatchTeams())

    private companion object {
        val LIVE_POSITION = PolymarketPositionId(conditionId = "condition", assetId = "asset-1")
        const val POLL_INTERVAL_MILLIS = 10_000L
        const val RETRY_DELAY_MILLIS = 2_000L
        const val QUOTE_SAMPLE_MILLIS = 300L
    }
}