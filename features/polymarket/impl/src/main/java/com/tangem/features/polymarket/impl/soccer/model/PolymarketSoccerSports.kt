package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.features.polymarket.impl.common.PolymarketTeamMatcher
import com.tangem.features.polymarket.impl.common.feed.model.converter.showsLiveBadge
import com.tangem.features.polymarket.impl.common.feed.model.converter.toSportsUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketSportsUM

internal fun PolymarketSoccerEvent.sportsUM(game: PolymarketSportsState.Game?): PolymarketSportsUM {
    val teams = teams.map { PolymarketSportsUM.Team(stringReference(displayName(it)), it.logoUrl) }
    val baseline = PolymarketSportsUM(
        home = teams.getOrNull(0),
        away = teams.getOrNull(1),
        homeScore = displayScore?.left?.toString(),
        awayScore = displayScore?.right?.toString(),
        period = period.shown(),
        isLive = showsLiveBadge(isLive = isLive, isEnded = isEnded == true, period = period),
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