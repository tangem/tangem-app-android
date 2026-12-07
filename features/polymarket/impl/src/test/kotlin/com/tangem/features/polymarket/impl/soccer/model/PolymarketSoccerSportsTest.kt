package com.tangem.features.polymarket.impl.soccer.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.PolymarketLiveScoresRepository
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketLiveScore
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.domain.polymarket.usecase.ObservePolymarketSportsStateUseCase
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.core.ui.extensions.stringReference
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketSoccerSportsTest {
    private val repository: PolymarketLiveScoresRepository = mockk()
    private val scores = MutableSharedFlow<PolymarketLiveScore>()
    private val connections = MutableStateFlow(false)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN reversed BFF sides WHEN socket merges THEN header stays in button order through stale REST and pause`(
        explicitOrdering: Boolean,
    ) = runTest {
        // Arrange
        val event = soccerEvent(emptyList()).let { event -> event.copy(
            gameId = "001", teams = event.teams.reversed().map {
                if (explicitOrdering) it else it.copy(ordering = null)
            }, dataFetchedAt = Instant.ofEpochSecond(100), score = "1-0",
        ) }
        val rest = MutableStateFlow(event)
        val resumed = MutableStateFlow(true)
        every { repository.observeConnectionState() } returns connections
        every { repository.observeLiveScores(emptySet()) } returns emptyFlow()
        every { repository.observeLiveScores(setOf("001")) } returns scores
        val useCase = ObservePolymarketSportsStateUseCase(
            repository, createTestingCoroutineDispatcherProvider(), testScheduler.timeSource,
        )
        val values = mutableListOf<PolymarketSportsState>()
        backgroundScope.launch { useCase.observeSoccer(rest, resumed).toList(values) }
        runCurrent()

        // Act
        scores.emit(PolymarketLiveScore(
            "001", "3-1", "2H", true, false, "Home", "Away", updatedAt = Instant.ofEpochSecond(110),
        ))
        runCurrent()
        val game = values.last().events.getValue("main")
        rest.value = event.copy(score = "0-0", dataFetchedAt = Instant.ofEpochSecond(105))
        runCurrent()
        resumed.value = false
        runCurrent()

        // Assert
        val header = event.sportsUM(game)
        assertThat(header).isEqualTo(event.sportsUM(null).copy(
            homeScore = "3", awayScore = "1", period = "2H", isLiveBadgeShown = true,
        ))
        assertThat(values.last().events.getValue("main")).isEqualTo(game)
        assertThat(scores.subscriptionCount.value).isEqualTo(0)
        resumed.value = true
        runCurrent()
        assertThat(scores.subscriptionCount.value).isEqualTo(1)
        verify { repository.observeLiveScores(setOf("001")) }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN soccer layout WHEN ordinary REST reverses teams THEN score stays aligned with soccer buttons`(
        reversed: Boolean,
    ) = runTest {
        // Arrange
        val event = soccerEvent(emptyList()).copy(gameId = "1", dataFetchedAt = Instant.ofEpochSecond(10))
        val rest = MutableStateFlow(event)
        val updates = MutableSharedFlow<PolymarketEvent>()
        every { repository.observeConnectionState() } returns connections
        every { repository.observeLiveScores(any()) } returns emptyFlow()
        val useCase = ObservePolymarketSportsStateUseCase(
            repository, createTestingCoroutineDispatcherProvider(), testScheduler.timeSource,
        )
        val values = mutableListOf<PolymarketSportsState>()
        backgroundScope.launch { useCase.observeSoccer(rest, MutableStateFlow(true), updates).toList(values) }
        runCurrent()

        // Act
        updates.emit(event.mainEvent().copy(
            teams = if (reversed) event.teams.reversed() else event.teams,
            score = if (reversed) "1-3" else "3-1", dataFetchedAt = Instant.ofEpochSecond(20),
        ))
        runCurrent()

        // Assert
        val header = event.sportsUM(values.last().events.getValue(event.id))
        assertThat(header).isEqualTo(event.sportsUM(null).copy(homeScore = "3", awayScore = "1"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["HT", "POST", "CAN", "INT", "AB", "SUS"])
    fun `GIVEN a nonterminal period WHEN rendered THEN phase is not mistaken for completion`(period: String) {
        // Arrange
        val event = soccerEvent(emptyList())
        val game = PolymarketSportsState.Game(
            "game", PolymarketSportsState.Score(1, 0), period, true, false,
            PolymarketSportsState.Team(event.teams[0], 0), PolymarketSportsState.Team(event.teams[1], 1), false,
        )

        // Act
        val header = event.sportsUM(game)

        // Assert
        assertThat(header.isLiveBadgeShown).isEqualTo(period == "HT")
        assertThat(header.period).isEqualTo(period)
    }

    @ParameterizedTest
    @CsvSource("1H, true", "HT, true", "CAN, false", "POST, false", "INT, false", "AB, false", "SUS, false", "sus, false")
    fun `GIVEN a live REST event without a socket game WHEN rendered THEN stopped periods hide the Live badge`(
        period: String,
        isLiveBadgeShown: Boolean,
    ) {
        // Arrange
        val event = soccerEvent(emptyList()).copy(period = period)

        // Act
        val header = event.sportsUM(null)

        // Assert
        assertThat(header.isLiveBadgeShown).isEqualTo(isLiveBadgeShown)
        assertThat(header.period).isEqualTo(period)
    }

    @ParameterizedTest
    @EnumSource(PolymarketMatchSport::class)
    fun `GIVEN team aliases WHEN header rendered THEN american football shows aliases and soccer full names`(
        sport: PolymarketMatchSport,
    ) {
        // Arrange
        val base = soccerEvent(emptyList(), sport)
        val event = base.copy(teams = base.teams.map { it.copy(alias = "${it.name} alias") })

        // Act
        val header = event.sportsUM(null)

        // Assert
        val suffix = if (sport == PolymarketMatchSport.AMERICAN_FOOTBALL) " alias" else ""
        assertThat(listOf(header.home?.name, header.away?.name)).containsExactly(
            stringReference("Home$suffix"), stringReference("Away$suffix"),
        ).inOrder()
    }

    @Test
    fun `GIVEN not started period WHEN header rendered THEN no period is shown`() {
        // Arrange
        val event = soccerEvent(emptyList(), PolymarketMatchSport.AMERICAN_FOOTBALL).copy(period = "NS", isLive = false)
        val game = PolymarketSportsState.Game(
            "game", null, "NS", false, false,
            PolymarketSportsState.Team(event.teams[0], 0), PolymarketSportsState.Team(event.teams[1], 1), false,
        )

        // Act
        val headers = listOf(event.sportsUM(null), event.sportsUM(game))

        // Assert
        assertThat(headers.map { it.period }).containsExactly(null, null)
    }

    @Test
    fun `GIVEN college teams sharing a nickname WHEN socket score merges THEN abbreviations keep scores on their teams`() {
        // Arrange
        val rice = PolymarketTeam("Owls", "rice", "Rice", null, "away")
        val temple = PolymarketTeam("Owls", "templ", "Temple", null, "home")
        val event = soccerEvent(emptyList(), PolymarketMatchSport.AMERICAN_FOOTBALL).copy(teams = listOf(rice, temple))
        val game = PolymarketSportsState.Game(
            "game", PolymarketSportsState.Score(home = 3, away = 1), "Q2", true, false,
            PolymarketSportsState.Team(temple, 0), PolymarketSportsState.Team(rice, 1), false,
        )

        // Act
        val header = event.sportsUM(game)

        // Assert
        assertThat(listOf(header.homeScore, header.awayScore)).containsExactly("1", "3").inOrder()
    }
}