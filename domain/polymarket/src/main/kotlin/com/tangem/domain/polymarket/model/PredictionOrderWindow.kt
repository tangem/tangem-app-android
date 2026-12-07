package com.tangem.domain.polymarket.model

class PredictionOrderWindow(
    private val eventId: String,
    private val window: PolymarketCryptoWindow,
    readAtMillis: Long,
) {

    val endMillis: Long = window.end.toEpochMilli()

    private val wasOverWhenRead = readAtMillis >= endMillis

    fun liveEventIdAt(nowMillis: Long): String? {
        val live = window.nextWindows.firstOrNull { next ->
            PolymarketCryptoWindowPhase.at(next.start, next.end, nowMillis) == PolymarketCryptoWindowPhase.LIVE
        }
        return live?.eventId ?: window.liveEventId?.takeIf { wasOverWhenRead && it != eventId }
    }
}