package com.tangem.features.polymarket.api

interface PolymarketFeatureToggles {
    val isPolymarketPhaseTwoEnabled: Boolean
    val isPolymarketFastOrdersEnabled: Boolean
    val isPolymarketEventChartsEnabled: Boolean

    /** Crypto Up/Down events. Depends on no other toggle: the order they open follows the fast-orders one. */
    val isPolymarketCryptoUpDownEnabled: Boolean
}