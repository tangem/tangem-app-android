package com.tangem.domain.polymarket.model

import java.math.BigDecimal

/** Card and market order belongs to the BFF. Team-scoped cards share a key and differ by teamSide. */
data class PolymarketSoccerCard(
    val key: Key,
    val sportsMarketType: String?,
    val markets: List<PolymarketMarket>,
    val content: Content,
) {
    enum class Key(val value: String, val isTeamScoped: Boolean = false) {
        MONEYLINE("moneyline"), RESULT("result"), SPREADS("spreads"), TOTALS("totals"),
        BOTH_TEAMS_TO_SCORE("both_teams_to_score"), FIRST_TO_SCORE("first_to_score"),
        TEAM_TOTALS("team_totals", isTeamScoped = true), EXACT_SCORE("exact_score"),
        FIRST_HALF_MONEYLINE("first_half_moneyline"), FIRST_HALF_SPREADS("first_half_spreads"),
        FIRST_HALF_TOTALS("first_half_totals"), SECOND_HALF_MONEYLINE("second_half_moneyline"),
        SECOND_HALF_SPREADS("second_half_spreads"), SECOND_HALF_TOTALS("second_half_totals"),
        Q1_MONEYLINE("q1_moneyline"), Q1_SPREADS("q1_spreads"), Q1_TOTALS("q1_totals"),
        Q2_MONEYLINE("q2_moneyline"), Q2_SPREADS("q2_spreads"), Q2_TOTALS("q2_totals"),
        Q3_MONEYLINE("q3_moneyline"), Q3_SPREADS("q3_spreads"), Q3_TOTALS("q3_totals"),
        Q4_MONEYLINE("q4_moneyline"), Q4_SPREADS("q4_spreads"), Q4_TOTALS("q4_totals"),
        FIRST_HALF_TEAM_TOTALS("first_half_team_totals", isTeamScoped = true),
        SECOND_HALF_TEAM_TOTALS("second_half_team_totals", isTeamScoped = true),
        EXACT_MARGIN("exact_margin"),
        Q1_BOTH_TEAMS_TO_SCORE_POINTS("q1_both_teams_to_score_points"),
        Q2_BOTH_TEAMS_TO_SCORE_POINTS("q2_both_teams_to_score_points"),
        Q3_BOTH_TEAMS_TO_SCORE_POINTS("q3_both_teams_to_score_points"),
        Q4_BOTH_TEAMS_TO_SCORE_POINTS("q4_both_teams_to_score_points"),
        TEAM_OFFENSIVE_YARDS("team_offensive_yards", isTeamScoped = true),
        TWO_POINT_CONVERSIONS("two_point_conversions"),
    }

    sealed interface Content {
        data class ThreeWay(val buttons: List<Button>) : Content
        data class TwoWay(val buttons: List<Button>) : Content
        data class SidePicker(val positions: List<Position>) : Content
        data class OverUnderPicker(val positions: List<Position>, val teamSide: TeamSide?) : Content
        data class YesNo(val buttons: List<Button>) : Content
        data class Rows(val rows: List<Button>) : Content
    }

    enum class TeamSide { LEFT, RIGHT }

    enum class ButtonSide(val value: String) {
        LEFT("left"), MIDDLE("middle"), RIGHT("right"), YES("yes"), NO("no"), OVER("over"), UNDER("under"),
    }

    /** Prices and trading metadata come from the referenced market/outcome, never the display label. */
    data class Button(val side: ButtonSide, val label: String, val marketId: String, val assetId: String)

    /** marketId identifies the position. line is the signed left-team handicap or the over/under threshold. */
    data class Position(
        val marketId: String,
        val pickerLabel: String,
        val line: BigDecimal,
        val isDefault: Boolean,
        val buttons: List<Button>,
    )
}