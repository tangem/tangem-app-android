package com.tangem.features.polymarket.api

interface PolymarketFeatureToggles {
    val isPolymarketPhaseTwoEnabled: Boolean
    val isPolymarketFastOrdersEnabled: Boolean

    /** Crypto Up/Down events. Depends on no other toggle: the order they open follows the fast-orders one. */
    val isPolymarketCryptoUpDownEnabled: Boolean

    /**
     * Live scores on the feeds, the cards built on them and live quotes of live events. Depends on no other
     * toggle: team abbreviations, filters and the category screen stay with phase two.
     */
    val isPolymarketSportsEnabled: Boolean

    /** The soccer match screen with its own scores and quotes. Depends on no other toggle. */
    val isPolymarketSoccerMatchEnabled: Boolean

    /** The american football match screen. Depends on no other toggle, the soccer one included. */
    val isPolymarketAmericanFootballMatchEnabled: Boolean

    /** Compact "My predictions" row with active and resolved counts on the Polymarket main screen. */
    val isPolymarketMainScreenEnabled: Boolean
}