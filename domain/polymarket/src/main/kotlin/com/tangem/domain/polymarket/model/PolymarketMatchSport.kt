package com.tangem.domain.polymarket.model

/** A sport the BFF lays out as a match screen; [value] is both the event type and the BFF path segment. */
enum class PolymarketMatchSport(val value: String) {
    SOCCER("soccer"),
    AMERICAN_FOOTBALL("american_football"),
}