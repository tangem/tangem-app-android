package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerTab

internal object PolymarketMatchTitles {

    private val CARD_RESOURCES = mapOf(
        PolymarketSoccerCard.Key.MONEYLINE to R.string.prediction_match_card_moneyline,
        PolymarketSoccerCard.Key.RESULT to R.string.prediction_match_card_result,
        PolymarketSoccerCard.Key.SPREADS to R.string.prediction_match_card_spreads,
        PolymarketSoccerCard.Key.TOTALS to R.string.prediction_match_card_totals,
        PolymarketSoccerCard.Key.BOTH_TEAMS_TO_SCORE to R.string.prediction_match_card_both_teams_to_score,
        PolymarketSoccerCard.Key.FIRST_TO_SCORE to R.string.prediction_match_card_first_to_score,
        PolymarketSoccerCard.Key.EXACT_SCORE to R.string.prediction_match_card_exact_score,
        PolymarketSoccerCard.Key.FIRST_HALF_MONEYLINE to R.string.prediction_match_card_first_half_moneyline,
        PolymarketSoccerCard.Key.FIRST_HALF_SPREADS to R.string.prediction_match_card_first_half_spreads,
        PolymarketSoccerCard.Key.FIRST_HALF_TOTALS to R.string.prediction_match_card_first_half_totals,
        PolymarketSoccerCard.Key.SECOND_HALF_MONEYLINE to R.string.prediction_match_card_second_half_moneyline,
        PolymarketSoccerCard.Key.SECOND_HALF_SPREADS to R.string.prediction_match_card_second_half_spreads,
        PolymarketSoccerCard.Key.SECOND_HALF_TOTALS to R.string.prediction_match_card_second_half_totals,
        PolymarketSoccerCard.Key.Q1_MONEYLINE to R.string.prediction_match_card_q1_winner,
        PolymarketSoccerCard.Key.Q1_SPREADS to R.string.prediction_match_card_q1_spreads,
        PolymarketSoccerCard.Key.Q1_TOTALS to R.string.prediction_match_card_q1_totals,
        PolymarketSoccerCard.Key.Q2_MONEYLINE to R.string.prediction_match_card_q2_winner,
        PolymarketSoccerCard.Key.Q2_SPREADS to R.string.prediction_match_card_q2_spreads,
        PolymarketSoccerCard.Key.Q2_TOTALS to R.string.prediction_match_card_q2_totals,
        PolymarketSoccerCard.Key.Q3_MONEYLINE to R.string.prediction_match_card_q3_winner,
        PolymarketSoccerCard.Key.Q3_SPREADS to R.string.prediction_match_card_q3_spreads,
        PolymarketSoccerCard.Key.Q3_TOTALS to R.string.prediction_match_card_q3_totals,
        PolymarketSoccerCard.Key.Q4_MONEYLINE to R.string.prediction_match_card_q4_winner,
        PolymarketSoccerCard.Key.Q4_SPREADS to R.string.prediction_match_card_q4_spreads,
        PolymarketSoccerCard.Key.Q4_TOTALS to R.string.prediction_match_card_q4_totals,
        PolymarketSoccerCard.Key.EXACT_MARGIN to R.string.prediction_match_card_exact_margin,
        PolymarketSoccerCard.Key.Q1_BOTH_TEAMS_TO_SCORE_POINTS to
            R.string.prediction_match_card_q1_both_teams_to_score_points,
        PolymarketSoccerCard.Key.Q2_BOTH_TEAMS_TO_SCORE_POINTS to
            R.string.prediction_match_card_q2_both_teams_to_score_points,
        PolymarketSoccerCard.Key.Q3_BOTH_TEAMS_TO_SCORE_POINTS to
            R.string.prediction_match_card_q3_both_teams_to_score_points,
        PolymarketSoccerCard.Key.Q4_BOTH_TEAMS_TO_SCORE_POINTS to
            R.string.prediction_match_card_q4_both_teams_to_score_points,
        PolymarketSoccerCard.Key.TWO_POINT_CONVERSIONS to R.string.prediction_match_card_two_point_conversions,
    )

    private val TEAM_CARD_RESOURCES = mapOf(
        PolymarketSoccerCard.Key.TEAM_TOTALS to R.string.prediction_match_card_team_totals,
        PolymarketSoccerCard.Key.FIRST_HALF_TEAM_TOTALS to R.string.prediction_match_card_first_half_team_totals,
        PolymarketSoccerCard.Key.SECOND_HALF_TEAM_TOTALS to R.string.prediction_match_card_second_half_team_totals,
        PolymarketSoccerCard.Key.TEAM_OFFENSIVE_YARDS to R.string.prediction_match_card_team_offensive_yards,
    )

    fun tab(key: PolymarketSoccerTab.Key): TextReference = when (key) {
        PolymarketSoccerTab.Key.GAME_LINES -> resourceReference(R.string.prediction_match_tab_game_lines)
        PolymarketSoccerTab.Key.EXACT_SCORE -> resourceReference(R.string.prediction_match_tab_exact_score)
        PolymarketSoccerTab.Key.FIRST_HALF -> resourceReference(R.string.prediction_match_tab_first_half)
        PolymarketSoccerTab.Key.SECOND_HALF -> resourceReference(R.string.prediction_match_tab_second_half)
        PolymarketSoccerTab.Key.TEAM_TOTALS -> resourceReference(R.string.prediction_match_tab_team_totals)
        PolymarketSoccerTab.Key.EXACT_MARGIN -> resourceReference(R.string.prediction_match_tab_exact_margin)
        PolymarketSoccerTab.Key.GAME_PROPS -> resourceReference(R.string.prediction_match_tab_game_props)
    }

    /** A team-scoped card has no title without its [teamName]. */
    fun card(key: PolymarketSoccerCard.Key, teamName: String?): TextReference? = when {
        !key.isTeamScoped -> CARD_RESOURCES[key]?.let(::resourceReference)
        teamName == null -> null
        else -> TEAM_CARD_RESOURCES[key]?.let { resourceReference(it, wrappedList(teamName)) }
    }
}