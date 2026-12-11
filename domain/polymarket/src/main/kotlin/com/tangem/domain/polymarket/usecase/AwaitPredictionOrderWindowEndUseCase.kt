package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.PolymarketServerClock
import kotlinx.coroutines.delay

const val WINDOW_END_CHECK_MILLIS = 1_000L

class AwaitPredictionOrderWindowEndUseCase(private val clock: PolymarketServerClock) {

    suspend operator fun invoke(endMillis: Long): Long {
        while (true) {
            val nowMillis = clock.nowMillis()
            if (nowMillis >= endMillis) return nowMillis

            val leftMillis = endMillis - clock.nowMillis()
            delay(timeMillis = leftMillis.coerceIn(minimumValue = 1, maximumValue = WINDOW_END_CHECK_MILLIS))
        }
    }
}