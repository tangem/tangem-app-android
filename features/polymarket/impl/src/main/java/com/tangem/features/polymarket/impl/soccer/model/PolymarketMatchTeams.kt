package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.domain.polymarket.model.PolymarketMatchSport
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketTeam

/** College teams can share a name ("Owls"), so american football shows the alias; soccer keeps full names. */
internal fun PolymarketSoccerEvent.displayName(team: PolymarketTeam): String = when (sport) {
    PolymarketMatchSport.SOCCER -> team.name
    PolymarketMatchSport.AMERICAN_FOOTBALL -> team.alias?.takeIf(String::isNotBlank) ?: team.name
}

internal fun PolymarketSoccerEvent.team(side: PolymarketSoccerCard.TeamSide): PolymarketTeam? = when (side) {
    PolymarketSoccerCard.TeamSide.LEFT -> teams.getOrNull(0)
    PolymarketSoccerCard.TeamSide.RIGHT -> teams.getOrNull(1)
}