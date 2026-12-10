package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.features.polymarket.impl.common.PolymarketEventFormatting
import com.tangem.features.polymarket.impl.common.PolymarketTeamMatcher
import com.tangem.features.polymarket.impl.common.showsLiveBadge
import com.tangem.features.polymarket.impl.common.feed.model.converter.toSportsUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketSportsUM
import com.tangem.features.polymarket.impl.soccer.ui.state.PolymarketSoccerUM
import java.time.ZoneId

internal fun PolymarketSoccerUM.Content.withGame(
    event: PolymarketSoccerEvent,
    game: PolymarketSportsState.Game?,
    zone: ZoneId = ZoneId.systemDefault(),
): PolymarketSoccerUM.Content {
    val sports = event.sportsUM(game)
    return copy(sports = sports, kickoff = event.kickoff(game, sports, zone))
}

private fun PolymarketSoccerEvent.kickoff(
    game: PolymarketSportsState.Game?,
    sports: PolymarketSportsUM,
    zone: ZoneId,
): TextReference? {
    val matched = game?.takeIf { it.gameId == gameId }
    val hasStarted = isLive || isEnded == true || matched?.isLive == true || matched?.isEnded == true
    if (hasStarted || sports.homeScore != null) return null
    return startTime?.let { stringReference(PolymarketEventFormatting.formatLocalDate(it, zone)) }
}

internal fun PolymarketSoccerEvent.sportsUM(game: PolymarketSportsState.Game?): PolymarketSportsUM {
    val teams = teams.map { PolymarketSportsUM.Team(stringReference(displayName(it)), it.logoUrl) }
    val baseline = PolymarketSportsUM(
        home = teams.getOrNull(0),
        away = teams.getOrNull(1),
        homeScore = displayScore?.left?.toString(),
        awayScore = displayScore?.right?.toString(),
        period = period.shown(),
        isLiveBadgeShown = showsLiveBadge(isLive = isLive, isEnded = isEnded == true, period = period),
    )
    if (game == null || game.gameId != gameId) return baseline
    val merged = game.toSportsUM()
    val homeIndex = game.home?.value?.let(::indexOf)
    val awayIndex = game.away?.value?.let(::indexOf)
    // REST event updates may order teams differently from the soccer layout and its price buttons.
    return merged.copy(
        home = baseline.home,
        away = baseline.away,
        period = merged.period.shown(),
        homeScore = when (0) {
            homeIndex -> merged.homeScore
            awayIndex -> merged.awayScore
            else -> null
        },
        awayScore = when (1) {
            homeIndex -> merged.homeScore
            awayIndex -> merged.awayScore
            else -> null
        },
    )
}

/** The american football provider reports "NS" until kickoff; the header shows nothing then, as on iOS. */
private fun String?.shown(): String? = this?.takeUnless { it.equals(NOT_STARTED_PERIOD, ignoreCase = true) }

private const val NOT_STARTED_PERIOD = "NS"

/** College teams can share a nickname ("Owls"), so a unique abbreviation decides before the name. */
private fun PolymarketSoccerEvent.indexOf(team: PolymarketTeam): Int? {
    val byAbbreviation = teams.indices.filter { index ->
        team.abbreviation != null && teams[index].abbreviation.equals(team.abbreviation, ignoreCase = true)
    }
    return byAbbreviation.singleOrNull()
        ?: PolymarketTeamMatcher.find(team.name, teams)?.let(teams::indexOf)
}