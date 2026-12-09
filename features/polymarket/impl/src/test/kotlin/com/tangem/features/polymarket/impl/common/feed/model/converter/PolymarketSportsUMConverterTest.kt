package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketSportsUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketSportsUMConverterTest {

    private val home = PolymarketTeam("São Paulo", "SAO1", "Trícolor", "home.png", "home")
    private val away = PolymarketTeam("Away", "AWY", null, "away.png", "away")

    @Test
    fun `GIVEN domain sides and oriented score WHEN mapped THEN presentation uses them directly`() {
        // Arrange
        val game = createGame()

        // Act
        val actual = PolymarketSportsUMConverter(false) { _, _, _, _, _ -> }.convert(createEvent(), game)

        // Assert
        assertThat(actual).isEqualTo(PolymarketSportsUM(
            home = PolymarketSportsUM.Team(stringReference("São Paulo"), "home.png"),
            away = PolymarketSportsUM.Team(stringReference("Away"), "away.png"),
            homeScore = "1", awayScore = "2", period = "Q3", isLiveBadgeShown = true,
        ))
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN sport and response order WHEN mapped THEN soccer leads with home and others with the first team`(
        model: LeadingModel,
    ) {
        // Arrange
        val teams = if (model.isAwayFirst) listOf(away, home) else listOf(home, away)
        val event = createEvent().copy(eventType = model.eventType, teams = teams)
        val game = createGame().copy(
            home = PolymarketSportsState.Team(home, teams.indexOf(home)),
            away = PolymarketSportsState.Team(away, teams.indexOf(away)),
        )
        val homeUM = PolymarketSportsUM.Team(stringReference("São Paulo"), "home.png")
        val awayUM = PolymarketSportsUM.Team(stringReference("Away"), "away.png")
        val expectedSports = if (model.isAwayLeading) {
            PolymarketSportsUM(awayUM, homeUM, homeScore = "2", awayScore = "1", period = "Q3", isLiveBadgeShown = true)
        } else {
            PolymarketSportsUM(homeUM, awayUM, homeScore = "1", awayScore = "2", period = "Q3", isLiveBadgeShown = true)
        }
        val expectedAssets = if (model.isAwayLeading) listOf("away", "home") else listOf("home", "away")
        val expectedTitles = if (model.isAwayLeading) listOf("AWY", "SAO1") else listOf("SAO1", "AWY")
        val expectedPrices = if (model.isAwayLeading) listOf("40¢", "60¢") else listOf("60¢", "40¢")
        val clicks = mutableListOf<Triple<String, String, String>>()
        val converter = PolymarketEventUMConverter(
            onEventClick = {},
            onOutcomeClick = { eventId, marketId, assetId -> clicks += Triple(eventId, marketId, assetId) },
            isPhaseTwoEnabled = true,
            isSportsEnabled = true,
        )

        // Act
        val actual = converter.convert(event, game)
        val outcomes = actual.rows.single().outcomes
        outcomes.forEach { it.onClick() }

        // Assert
        assertThat(actual.sports).isEqualTo(expectedSports)
        assertThat(outcomes.map { it.assetId }).containsExactlyElementsIn(expectedAssets).inOrder()
        assertThat(outcomes.map { it.title }).containsExactlyElementsIn(expectedTitles.map(::stringReference)).inOrder()
        assertThat(outcomes.map { it.price }).containsExactlyElementsIn(expectedPrices.map(::stringReference)).inOrder()
        assertThat(outcomes.map { it.accent })
            .containsExactly(PolymarketOutcomeAccent.Info, PolymarketOutcomeAccent.Error).inOrder()
        assertThat(clicks).containsExactlyElementsIn(expectedAssets.map { Triple("event-1", "market-1", it) }).inOrder()
    }

    @Test
    fun `GIVEN unresolved domain score WHEN mapped THEN numbers are not guessed`() {
        // Arrange
        val game = createGame().copy(score = null)

        // Act
        val actual = PolymarketSportsUMConverter(false) { _, _, _, _, _ -> }.convert(createEvent(), game)

        // Assert
        assertThat(actual.homeScore).isNull()
        assertThat(actual.awayScore).isNull()
    }

    @Test
    fun `GIVEN missing REST ordering WHEN domain resolves sides THEN the sports card uses those sides`() {
        // Arrange
        val event = createEvent().copy(teams = listOf(away.copy(ordering = null), home.copy(ordering = null)))
        val game = createGame().copy(
            home = PolymarketSportsState.Team(event.teams!![1], 1),
            away = PolymarketSportsState.Team(event.teams!![0], 0),
        )

        // Act
        val actual = PolymarketEventUMConverter({}, { _, _, _ -> }, isPhaseTwoEnabled = true, isSportsEnabled = true).convert(event, game)

        // Assert
        assertThat(actual.sports?.homeScore).isEqualTo("1")
        assertThat(actual.sports?.awayScore).isEqualTo("2")
        assertThat(actual.rows.single().outcomes.map { it.assetId }).containsExactly("home", "away").inOrder()
    }

    @Test
    fun `GIVEN a reordered REST snapshot WHEN domain still has old indices THEN buttons are not reversed`() {
        // Arrange
        val event = createEvent().copy(teams = listOf(home, away))

        // Act
        val actual = PolymarketEventUMConverter({}, { _, _, _ -> }, isPhaseTwoEnabled = true, isSportsEnabled = true).convert(event, createGame())

        // Assert
        assertThat(actual.sports).isNull()
        assertThat(actual.rows.single().outcomes.map { it.assetId }).containsExactly("away", "home").inOrder()
    }

    @ParameterizedTest
    @ValueSource(strings = ["CAN", "POST", "INT", "AB", "SUS", "int", "Post", "sus"])
    fun `GIVEN stopped provider period WHEN mapped THEN only the Live badge is hidden`(period: String) {
        // Arrange
        val game = createGame().copy(period = period)

        // Act
        val actual = PolymarketEventUMConverter({}, { _, _, _ -> }, isPhaseTwoEnabled = true, isSportsEnabled = true).convert(createEvent(), game)

        // Assert
        assertThat(actual.sports?.isLiveBadgeShown).isFalse()
        assertThat(actual.sports?.period).isEqualTo(period)
        assertThat(actual.rows.single().outcomes).hasSize(2)
    }

    @ParameterizedTest
    @ValueSource(strings = ["SAO PAULO", " São Paulo ", "tricolor"])
    fun `GIVEN normalized team labels WHEN mapped THEN sports header and outcome titles agree`(label: String) {
        // Arrange
        val event = createEvent(label)
        val clicks = mutableListOf<Triple<String, String, String>>()
        val converter = PolymarketEventUMConverter(
            onEventClick = {},
            onOutcomeClick = { eventId, marketId, assetId -> clicks += Triple(eventId, marketId, assetId) },
            isPhaseTwoEnabled = true, isSportsEnabled = true,
        )

        // Act
        val actual = converter.convert(event, createGame())
        val outcomes = actual.rows.single().outcomes
        outcomes.forEach { it.onClick() }

        // Assert
        assertThat(actual.sports?.home?.name).isEqualTo(stringReference("São Paulo"))
        assertThat(outcomes.map { it.title }).containsExactly(stringReference("SAO1"), stringReference("AWY")).inOrder()
        assertThat(outcomes.map { it.price }).containsExactly(stringReference("60¢"), stringReference("40¢")).inOrder()
        assertThat(clicks).containsExactly(
            Triple("event-1", "market-1", "home"), Triple("event-1", "market-1", "away"),
        ).inOrder()
    }

    @Test
    fun `GIVEN one missing team abbreviation WHEN mapping sports buttons THEN both use full team names`() {
        // Arrange
        val other = away.copy(abbreviation = null)
        val event = createEvent("Tricolor").copy(teams = listOf(home, other))
        val game = createGame().copy(
            home = PolymarketSportsState.Team(home, 0),
            away = PolymarketSportsState.Team(other, 1),
        )

        // Act
        val actual = PolymarketEventUMConverter({}, { _, _, _ -> }, isPhaseTwoEnabled = true, isSportsEnabled = true).convert(event, game)

        // Assert
        assertThat(actual.rows.single().outcomes.map { it.title })
            .containsExactly(stringReference("São Paulo"), stringReference("Away")).inOrder()
    }

    @ParameterizedTest
    @ValueSource(strings = ["SAO1", "Unknown"])
    fun `GIVEN a label matching neither team name nor alias WHEN mapped THEN the ordinary card stays`(label: String) {
        // Arrange
        val event = createEvent(label)

        // Act
        val actual = PolymarketEventUMConverter({}, { _, _, _ -> }, isPhaseTwoEnabled = true, isSportsEnabled = true).convert(event, createGame())

        // Assert
        assertThat(actual.sports).isNull()
        assertThat(actual.rows.single().outcomes.map { it.title })
            .containsExactly(stringReference("Away"), stringReference(label)).inOrder()
    }

    @ParameterizedTest
    @ValueSource(strings = ["Draw", "Tie", "Draw (São Paulo vs Away)"])
    fun `GIVEN a single market with three outcomes WHEN mapped THEN it is not an iOS moneyline`(draw: String) {
        // Arrange
        val event = createEvent()
        val market = event.markets.single()
        val withDraw = event.copy(markets = listOf(market.copy(outcomes = market.outcomes + createPolymarketOutcome(title = draw))))

        // Act
        val actual = PolymarketEventUMConverter({}, { _, _, _ -> }, isPhaseTwoEnabled = true, isSportsEnabled = true).convert(withDraw, createGame())

        // Assert
        assertThat(actual.sports).isNull()
        assertThat(actual.rows.single().outcomes).hasSize(3)
    }

    @ParameterizedTest
    @ValueSource(strings = ["Draw (São Paulo vs Away)", "Draw", "Tie", " draw (São Paulo vs Away) "])
    fun `GIVEN three team win markets WHEN mapped THEN only the iOS draw prefix forms a sports card`(draw: String) {
        // Arrange
        val clicks = mutableListOf<Triple<String, String, String>>()
        val event = createEvent().copy(
            totalMarketsCount = 3,
            markets = listOf("Away", draw, "São Paulo").mapIndexed { index, label ->
                createPolymarketMarket(
                    id = label, groupItemTitle = label,
                    outcomes = listOf(
                        createPolymarketOutcome(assetId = "$label-yes", title = " Yes ", probability = BigDecimal(index + 1).movePointLeft(1)),
                        createPolymarketOutcome(assetId = "$label-no", title = "No"),
                    ),
                )
            },
        )
        val converter = PolymarketEventUMConverter(
            {}, { eventId, marketId, assetId -> clicks += Triple(eventId, marketId, assetId) }, isPhaseTwoEnabled = true, isSportsEnabled = true,
        )

        // Act
        val actual = converter.convert(event, createGame())
        actual.rows.flatMap { it.outcomes }.forEach { it.onClick() }

        // Assert
        if (draw.startsWith("Draw (")) {
            assertThat(actual.sports).isNotNull()
            assertThat(actual.rows.single().outcomes.map { it.title })
                .containsExactly(
                    stringReference("SAO1"), resourceReference(R.string.prediction_sports_draw), stringReference("AWY"),
                ).inOrder()
            assertThat(clicks).containsExactly(
                Triple("event-1", "São Paulo", "São Paulo-yes"),
                Triple("event-1", draw, "$draw-yes"),
                Triple("event-1", "Away", "Away-yes"),
            ).inOrder()
        } else {
            assertThat(actual.sports).isNull()
            assertThat(actual.rows).hasSize(3)
        }
    }

    @Test
    fun `GIVEN a game outcome click WHEN a score card outcome tapped THEN it gets the event, game and presentation`() {
        // Arrange
        val clicks = mutableListOf<Triple<String, PolymarketSportsState.Game, PolymarketOutcomePresentation>>()
        val event = createEvent()
        val game = createGame()
        val converter = PolymarketEventUMConverter(
            onEventClick = {},
            onOutcomeClick = { _, _, _ -> error("not a score card outcome") },
            isPhaseTwoEnabled = true,
            isSportsEnabled = true,
            onGameOutcomeClick = { clickedEvent, clickedGame, _, assetId, presentation ->
                clicks += Triple(assetId, clickedGame, presentation)
                assertThat(clickedEvent).isEqualTo(event)
            },
        )

        // Act
        converter.convert(event, game).rows.single().outcomes.forEach { it.onClick() }

        // Assert
        assertThat(clicks).containsExactly(
            Triple("home", game, PolymarketOutcomePresentation(stringReference("SAO1"), PolymarketOutcomeAccent.Info)),
            Triple("away", game, PolymarketOutcomePresentation(stringReference("AWY"), PolymarketOutcomeAccent.Error)),
        ).inOrder()
    }

    @Test
    fun `GIVEN away leading non soccer live card WHEN outcomes tapped THEN presentation follows reversed team order`() {
        // Arrange
        val picks = mutableListOf<Pair<String, PolymarketOutcomePresentation>>()
        val event = createEvent().copy(eventType = "american_football")
        val game = createGame()
        val converter = PolymarketEventUMConverter(
            onEventClick = {},
            onOutcomeClick = { _, _, _ -> error("not a score card outcome") },
            isPhaseTwoEnabled = true,
            isSportsEnabled = true,
            onGameOutcomeClick = { _, _, _, assetId, presentation -> picks += assetId to presentation },
        )

        // Act
        converter.convert(event, game).rows.single().outcomes.forEach { it.onClick() }

        // Assert
        assertThat(picks).containsExactly(
            "away" to PolymarketOutcomePresentation(stringReference("AWY"), PolymarketOutcomeAccent.Info),
            "home" to PolymarketOutcomePresentation(stringReference("SAO1"), PolymarketOutcomeAccent.Error),
        ).inOrder()
    }

    @Test
    fun `GIVEN a three-way live score card WHEN outcomes tapped THEN each click gets its picked title and accent`() {
        // Arrange
        val picks = mutableListOf<Pair<String, PolymarketOutcomePresentation>>()
        val draw = "Draw (São Paulo vs Away)"
        val event = createEvent().copy(
            totalMarketsCount = 3,
            markets = listOf("Away", draw, "São Paulo").mapIndexed { index, label ->
                createPolymarketMarket(
                    id = label,
                    groupItemTitle = label,
                    outcomes = listOf(
                        createPolymarketOutcome(
                            assetId = "$label-yes",
                            title = "Yes",
                            probability = BigDecimal(index + 1).movePointLeft(1),
                        ),
                        createPolymarketOutcome(assetId = "$label-no", title = "No"),
                    ),
                )
            },
        )
        val converter = PolymarketEventUMConverter(
            onEventClick = {},
            onOutcomeClick = { _, _, _ -> error("not a score card outcome") },
            isPhaseTwoEnabled = true,
            isSportsEnabled = true,
            onGameOutcomeClick = { _, _, _, assetId, presentation -> picks += assetId to presentation },
        )

        // Act
        converter.convert(event, createGame()).rows.single().outcomes.forEach { it.onClick() }

        // Assert
        assertThat(picks).containsExactly(
            "São Paulo-yes" to PolymarketOutcomePresentation(stringReference("SAO1"), PolymarketOutcomeAccent.Info),
            "$draw-yes" to PolymarketOutcomePresentation(
                resourceReference(R.string.prediction_sports_draw),
                PolymarketOutcomeAccent.Neutral,
            ),
            "Away-yes" to PolymarketOutcomePresentation(stringReference("AWY"), PolymarketOutcomeAccent.Error),
        ).inOrder()
    }

    private fun provideTestModels() = listOf(
        LeadingModel(eventType = "soccer", isAwayFirst = true, isAwayLeading = false),
        LeadingModel(eventType = "soccer", isAwayFirst = false, isAwayLeading = false),
        LeadingModel(eventType = "american_football", isAwayFirst = true, isAwayLeading = true),
        LeadingModel(eventType = "american_football", isAwayFirst = false, isAwayLeading = false),
        LeadingModel(eventType = null, isAwayFirst = true, isAwayLeading = true),
    )

    data class LeadingModel(val eventType: String?, val isAwayFirst: Boolean, val isAwayLeading: Boolean)

    private fun createEvent(homeLabel: String = "São Paulo") = createPolymarketEvent(
        markets = listOf(createPolymarketMarket(outcomes = listOf(
            createPolymarketOutcome(assetId = "away", title = "Away", probability = BigDecimal("0.4")),
            createPolymarketOutcome(assetId = "home", title = homeLabel, probability = BigDecimal("0.6")),
        ))),
    ).copy(gameId = "11", teams = listOf(away, home), eventType = "soccer")

    private fun createGame() = PolymarketSportsState.Game(
        gameId = "11", score = PolymarketSportsState.Score(1, 2), period = "Q3", isLive = true,
        isEnded = false, isStale = false,
        home = PolymarketSportsState.Team(home, restIndex = 1),
        away = PolymarketSportsState.Team(away, restIndex = 0),
    )
}