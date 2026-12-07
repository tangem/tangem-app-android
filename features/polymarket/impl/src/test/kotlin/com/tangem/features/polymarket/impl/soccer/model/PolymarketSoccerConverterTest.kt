package com.tangem.features.polymarket.impl.soccer.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketSportsUM
import com.tangem.features.polymarket.impl.common.positions.PolymarketHeldOutcomes
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

internal class PolymarketSoccerConverterTest {
    @Test
    fun `GIVEN BFF display order opposed to home-away WHEN converted THEN teams and scores retain display order`() {
        // Arrange
        val event = soccerEvent(emptyList()).let { it.copy(teams = it.teams.reversed(), score = "3-1", period = "VFT") }

        // Act
        val actual = PolymarketSoccerConverter {}.convert(event, PolymarketSoccerSelection().reconcile(event))

        // Assert
        assertThat(actual.sports).isEqualTo(PolymarketSportsUM(
            home = PolymarketSportsUM.Team(stringReference("Away"), null),
            away = PolymarketSportsUM.Team(stringReference("Home"), null),
            homeScore = "3", awayScore = "1", period = "VFT", isLive = true,
        ))
    }

    @Test
    fun `GIVEN prematch with missing score WHEN converted THEN kickoff uses ET and scores stay absent`() {
        // Arrange
        val event = soccerEvent(emptyList()).copy(
            score = null, isLive = false, period = null, startTime = java.time.Instant.parse("2026-11-12T20:00:00Z"),
        )

        // Act
        val actual = PolymarketSoccerConverter {}.convert(event, PolymarketSoccerSelection().reconcile(event))

        // Assert
        assertThat(actual.kickoff).isEqualTo(stringReference("Nov 12, 2026, 3:00 PM ET"))
        assertThat(actual.sports).isEqualTo(PolymarketSportsUM(
            home = PolymarketSportsUM.Team(stringReference("Home"), null),
            away = PolymarketSportsUM.Team(stringReference("Away"), null),
            homeScore = null, awayScore = null, period = null, isLive = false,
        ))
    }

    @Test
    fun `GIVEN the my bets sheet open WHEN nothing is held THEN there is no my bets section`() {
        // Arrange
        val event = soccerEvent(listOf(twoWayCard()))

        // Act
        val actual = PolymarketSoccerConverter {}.convert(
            event = event,
            selection = PolymarketSoccerSelection().reconcile(event),
            held = PolymarketHeldOutcomes(),
            isMyBetsEnabled = true,
            isMyBetsShown = true,
        )

        // Assert
        assertThat(actual.myBets).isNull()
    }

    @Test
    fun `GIVEN the my bets sheet open WHEN a bet is held THEN the sheet is shown`() {
        // Arrange
        val event = soccerEvent(listOf(twoWayCard()))

        // Act
        val actual = PolymarketSoccerConverter {}.convert(
            event = event,
            selection = PolymarketSoccerSelection().reconcile(event),
            held = PolymarketHeldOutcomes(confirming = setOf("left-asset")),
            isMyBetsEnabled = true,
            isMyBetsShown = true,
        )

        // Assert
        assertThat(actual.myBets?.isSheetShown).isTrue()
    }

    @Test
    fun `GIVEN my bets disabled WHEN a bet is held THEN there is no my bets section`() {
        // Arrange
        val event = soccerEvent(listOf(twoWayCard()))

        // Act
        val actual = PolymarketSoccerConverter {}.convert(
            event = event,
            selection = PolymarketSoccerSelection().reconcile(event),
            held = PolymarketHeldOutcomes(confirming = setOf("left-asset")),
            isMyBetsEnabled = false,
            isMyBetsShown = true,
        )

        // Assert
        assertThat(actual.myBets).isNull()
    }

    @ParameterizedTest
    @CsvSource(
        "false, false, , true",
        "true, false, SUS, false",
        "true, false, 1H, false",
        "false, true, FT, false",
    )
    fun `GIVEN a match phase without a score WHEN converted THEN kickoff shows only before the match`(
        isLive: Boolean,
        isEnded: Boolean,
        period: String?,
        isKickoffShown: Boolean,
    ) {
        // Arrange
        val event = soccerEvent(emptyList()).copy(
            score = null, isLive = isLive, isEnded = isEnded, period = period,
            startTime = java.time.Instant.parse("2026-11-12T20:00:00Z"),
        )

        // Act
        val actual = PolymarketSoccerConverter {}.convert(event, PolymarketSoccerSelection().reconcile(event))

        // Assert
        assertThat(actual.kickoff != null).isEqualTo(isKickoffShown)
    }

    @ParameterizedTest
    @CsvSource("true, false, SUS", "false, true, FT")
    fun `GIVEN a prematch REST event WHEN the socket game starts or ends without a score THEN kickoff is hidden`(
        isLive: Boolean,
        isEnded: Boolean,
        period: String,
    ) {
        // Arrange
        val event = soccerEvent(emptyList()).copy(
            score = null, isLive = false, period = null, startTime = java.time.Instant.parse("2026-11-12T20:00:00Z"),
        )
        val content = PolymarketSoccerConverter {}.convert(event, PolymarketSoccerSelection().reconcile(event))
        val game = PolymarketSportsState.Game(
            "game", null, period, isLive, isEnded,
            PolymarketSportsState.Team(event.teams[0], 0), PolymarketSportsState.Team(event.teams[1], 1), false,
        )

        // Act
        val actual = content.withGame(event, game)

        // Assert
        assertThat(content.kickoff).isNotNull()
        assertThat(actual.kickoff).isNull()
        assertThat(actual.sports.isLive).isFalse()
    }
}