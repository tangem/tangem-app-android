package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM

internal class PolymarketSoccerMyBetsSheet {

    var isShown: Boolean = false
        private set

    private var pendingCashOut: PolymarketBetUM? = null

    fun open() {
        pendingCashOut = null
        isShown = true
    }

    fun close() {
        isShown = false
    }

    fun closeForCashOut(bet: PolymarketBetUM): Boolean {
        if (!isShown) return false
        pendingCashOut = bet
        isShown = false
        return true
    }

    fun takePendingCashOut(): PolymarketBetUM? = pendingCashOut.also { pendingCashOut = null }
}