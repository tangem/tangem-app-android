package com.tangem.features.polymarket.impl.common.feed.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.FakeSlotHost
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.features.polymarket.impl.crypto.model.cryptoWindowId
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderConfig
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketFeedOrdersTest {

    private val wallet = UserWalletId("ab")
    private val router: Router = mockk(relaxed = true)
    private val messages: UiMessageSender = mockk(relaxed = true)
    private val teams = listOf(
        PolymarketTeam("Home", "HOM", null, null, "home"),
        PolymarketTeam("Away", "AWY", null, null, "away"),
    )

    private val pick = PolymarketOutcomePresentation(
        title = stringReference("HOM"),
        accent = PolymarketOutcomeAccent.Info,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(router, messages)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggles and game state WHEN a score card outcome tapped THEN quick order opens as on iOS`(
        model: GameModel,
    ) {
        // Arrange
        val orders = createOrders(
            sports = model.sports,
            fastOrders = model.fastOrders,
            soccerMatch = model.soccerMatch,
            americanFootballMatch = model.americanFootballMatch,
        )
        val quickOrders = FakeSlotHost(orders.quickOrderNavigation)
        val event = createPolymarketEvent(id = "event", title = "Home vs Away")
            .copy(eventType = model.eventType, teams = teams)

        // Act
        orders.buyInGame(event, createGame(isLive = model.isLive, isEnded = model.isEnded), "market", "token", pick)

        // Assert
        val expectedEvent = PredictionsAnalytics.EventProperties.from(event)
        if (model.opensQuickOrder) {
            assertThat(quickOrders.configuration).isEqualTo(
                PolymarketQuickOrderConfig(
                    order = PlacePredictionComponent.Params.Buy(
                        userWalletId = wallet,
                        eventId = "event",
                        marketId = "market",
                        assetId = "token",
                        outcomePresentation = pick,
                        analyticsEvent = expectedEvent,
                    ),
                    eventTitle = "Home vs Away",
                    windowEndMillis = null,
                ),
            )
            verify(exactly = 0) { router.push(any(), any()) }
        } else {
            assertThat(quickOrders.configuration).isNull()
            verify {
                router.push(
                    PolymarketRoute.PlacePrediction(
                        userWalletId = wallet,
                        eventId = "event",
                        marketId = "market",
                        assetId = "token",
                        outcomePresentation = pick,
                        analyticsEvent = expectedEvent,
                    ),
                )
            }
        }
    }

    @Test
    fun `GIVEN fast orders WHEN a regular card outcome tapped THEN the order screen opens`() {
        // Arrange
        val orders = createOrders(sports = true, fastOrders = true, soccerMatch = true)
        val quickOrders = FakeSlotHost(orders.quickOrderNavigation)
        val event = createPolymarketEvent(id = "event")

        // Act
        orders.buy(event, "market", "token")

        // Assert
        assertThat(quickOrders.configuration).isNull()
        verify {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = wallet,
                    eventId = "event",
                    marketId = "market",
                    assetId = "token",
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(event),
                ),
            )
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN fast orders either way WHEN a crypto Up Down card outcome tapped THEN quick order opens as on iOS`(
        fastOrders: Boolean,
    ) {
        // Arrange
        val orders = createOrders(sports = false, fastOrders = fastOrders, soccerMatch = false)
        val quickOrders = FakeSlotHost(orders.quickOrderNavigation)
        val event = createCryptoEvent(index = 1)
        val windowEndMillis = event.cryptoWindow?.end?.toEpochMilli()

        // Act
        orders.buyInCryptoWindow(event, "market-1", "up-1")

        // Assert
        assertThat(quickOrders.configuration).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Buy(
                    userWalletId = wallet,
                    eventId = cryptoWindowId(1),
                    marketId = "market-1",
                    assetId = "up-1",
                    closesAtMillis = windowEndMillis,
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(event),
                ),
                eventTitle = "Bitcoin Up or Down 1",
                windowEndMillis = windowEndMillis,
            ),
        )
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN restricted region WHEN a crypto Up Down card outcome tapped THEN nothing opens`() {
        // Arrange
        val orders = createOrders(sports = false, fastOrders = true, soccerMatch = false, isRestricted = true)
        val quickOrders = FakeSlotHost(orders.quickOrderNavigation)

        // Act
        orders.buyInCryptoWindow(createCryptoEvent(index = 1), "market-1", "up-1")

        // Assert
        assertThat(quickOrders.configuration).isNull()
        verify(exactly = 0) { router.push(any(), any()) }
        verify { messages.send(regionRestrictionsMessage()) }
    }

    @Test
    fun `GIVEN a 3-way soccer card WHEN an outcome is tapped THEN quick order gets that market title`() {
        // Arrange
        val orders = createOrders(sports = true, fastOrders = true, soccerMatch = true)
        val quickOrders = FakeSlotHost(orders.quickOrderNavigation)
        val event = createPolymarketEvent(
            id = "event",
            title = "Arsenal vs. Chelsea",
            markets = listOf(
                createPolymarketMarket(id = "home-win", title = "Will Arsenal win?", groupItemTitle = "Arsenal"),
                createPolymarketMarket(id = "draw", title = "Will Arsenal vs. Chelsea end in a draw?", groupItemTitle = "Draw"),
                createPolymarketMarket(id = "away-win", title = "Will Chelsea win?", groupItemTitle = "Chelsea"),
            ),
        ).copy(eventType = "soccer", teams = teams)

        // Act
        orders.buyInGame(event, createGame(isLive = true, isEnded = false), "home-win", "yes-home", pick)

        // Assert
        assertThat(quickOrders.configuration).isEqualTo(
            PolymarketQuickOrderConfig(
                order = PlacePredictionComponent.Params.Buy(
                    userWalletId = wallet,
                    eventId = "event",
                    marketId = "home-win",
                    assetId = "yes-home",
                    outcomePresentation = pick,
                    analyticsEvent = PredictionsAnalytics.EventProperties.from(event),
                ),
                eventTitle = "Will Arsenal win?",
                windowEndMillis = null,
            ),
        )
    }

    @Test
    fun `GIVEN restricted region WHEN a live score card outcome tapped THEN nothing opens`() {
        // Arrange
        val orders = createOrders(sports = true, fastOrders = true, soccerMatch = true, isRestricted = true)
        val quickOrders = FakeSlotHost(orders.quickOrderNavigation)
        val event = createPolymarketEvent(id = "event").copy(eventType = "basketball", teams = teams)

        // Act
        orders.buyInGame(event, createGame(isLive = true, isEnded = false), "market", "token", pick)

        // Assert
        assertThat(quickOrders.configuration).isNull()
        verify(exactly = 0) { router.push(any(), any()) }
        verify { messages.send(regionRestrictionsMessage()) }
    }

    private fun provideTestModels() = listOf(
        GameModel(eventType = "basketball", isLive = true, opensQuickOrder = true),
        GameModel(eventType = "basketball", isLive = false, isEnded = true, opensQuickOrder = false),
        GameModel(eventType = "basketball", isLive = true, isEnded = true, opensQuickOrder = false),
        GameModel(eventType = "soccer", isLive = false, isEnded = true, opensQuickOrder = true),
        GameModel(eventType = "soccer", isLive = false, isEnded = true, soccerMatch = false, opensQuickOrder = false),
        GameModel(
            eventType = "american_football",
            isLive = false,
            isEnded = true,
            americanFootballMatch = true,
            opensQuickOrder = true,
        ),
        GameModel(eventType = "basketball", isLive = true, fastOrders = false, opensQuickOrder = false),
        GameModel(eventType = "soccer", isLive = true, fastOrders = false, opensQuickOrder = false),
        GameModel(eventType = "basketball", isLive = true, sports = false, opensQuickOrder = false),
    )

    data class GameModel(
        val eventType: String,
        val isLive: Boolean,
        val opensQuickOrder: Boolean,
        val isEnded: Boolean = false,
        val sports: Boolean = true,
        val fastOrders: Boolean = true,
        val soccerMatch: Boolean = true,
        val americanFootballMatch: Boolean = false,
    )

    private fun createOrders(
        sports: Boolean,
        fastOrders: Boolean,
        soccerMatch: Boolean,
        americanFootballMatch: Boolean = false,
        isRestricted: Boolean = false,
    ) = PolymarketFeedOrders(
        userWalletId = wallet,
        router = router,
        messageSender = messages,
        regionAccess = mockk<PredictionRegionAccess> { every { this@mockk.isRestricted } returns isRestricted },
        toggles = mockk<PolymarketFeatureToggles> {
            every { isPolymarketSportsEnabled } returns sports
            every { isPolymarketFastOrdersEnabled } returns fastOrders
            every { isPolymarketSoccerMatchEnabled } returns soccerMatch
            every { isPolymarketAmericanFootballMatchEnabled } returns americanFootballMatch
        },
    )

    private fun createGame(isLive: Boolean, isEnded: Boolean) = PolymarketSportsState.Game(
        gameId = "game",
        score = PolymarketSportsState.Score(1, 0),
        period = "Q2",
        isLive = isLive,
        isEnded = isEnded,
        home = PolymarketSportsState.Team(teams[0], restIndex = 0),
        away = PolymarketSportsState.Team(teams[1], restIndex = 1),
        isStale = false,
    )
}