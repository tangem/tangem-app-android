package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM

internal class PolymarketSoccerMyBetsSheet {

    enum class CashOutAction {
        RUN_NOW,
        WAIT_FOR_DISMISS,
        IGNORE,
    }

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

    fun clearPendingCashOut() {
        pendingCashOut = null
    }

    fun requestCashOut(bet: PolymarketBetUM): CashOutAction = when {
        isShown -> {
            pendingCashOut = bet
            isShown = false
            CashOutAction.WAIT_FOR_DISMISS
        }
        pendingCashOut != null -> CashOutAction.IGNORE
        else -> CashOutAction.RUN_NOW
    }

    fun takePendingCashOut(): PolymarketBetUM? = pendingCashOut.also { pendingCashOut = null }
}