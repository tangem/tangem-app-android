package com.tangem.domain.markets

import org.joda.time.DateTime
import java.math.BigDecimal

/**
 * Indicator readings for a single coin
 *
 * @param symbol   coin symbol (e.g. `BTC`)
 * @param readings indicator readings
 */
data class CoinIndicators(
    val symbol: String,
    val readings: List<Reading>,
) {

    /**
     * Single indicator reading for a coin
     *
     * @param type      indicator type
     * @param name      human-readable indicator name for display, as sent by the backend
     * @param timeframe reading timeframe — present for every indicator type
     * @param value     RSI value; MACD histogram; galaxy/sentiment score (0–100);
     *                  MA_CROSS deviation of SMA50 from SMA200, in percent.
     *                  `null` for non-signal states
     * @param signal    interpreted signal
     * @param updatedAt timestamp of the last stored value, or `null`
     */
    data class Reading(
        val type: Type,
        val name: String,
        val timeframe: Timeframe,
        val value: BigDecimal?,
        val signal: Signal,
        val updatedAt: DateTime?,
    ) {

        /**
         * Technical (RSI, MACD, MA_CROSS) and social (GALAXY_SCORE, SENTIMENT) indicator types
         */
        enum class Type {
            RSI,
            MACD,
            MA_CROSS,
            GALAXY_SCORE,
            SENTIMENT,
        }

        /**
         * Timeframe of an indicator reading: `24h` / `7d` / `1m` on the wire
         */
        enum class Timeframe {
            DAY,
            WEEK,
            MONTH,
        }

        /**
         * Interpreted indicator signal
         */
        enum class Signal {

            POSITIVE,

            NEGATIVE,

            NEUTRAL,

            /** Not enough history to compute the indicator (e.g. MA cross without SMA200) */
            INSUFFICIENT_DATA,

            /** No data to interpret: not meaningful for the asset (stablecoins), or no fresh data */
            NOT_AVAILABLE,
        }
    }

    /**
     * Whether the sentiment badge must be suppressed because nothing in the readings can be interpreted:
     * either there are no readings at all, or every one of them is [Reading.Signal.NOT_AVAILABLE].
     * Judged over all readings, not per timeframe — an asset the backend has nothing to say about
     * (a stablecoin, say) is badge-less on every timeframe, rather than showing a misleading "Neutral"
     */
    fun shouldHideBadge(): Boolean {
        return readings.all { reading -> reading.signal == Reading.Signal.NOT_AVAILABLE }
    }

    /**
     * Whether the backend does not calculate an outlook for the coin at all (a stablecoin, say): readings are there,
     * every one of them is [Reading.Signal.NOT_AVAILABLE] and none was ever stored ([Reading.updatedAt] is `null`).
     * `not_available` also marks stale data, but that coin had values once, so its `updatedAt` is set and the
     * outlook screen stays to explain it. No readings at all is a response that has not loaded yet
     */
    fun hasNoOutlook(): Boolean {
        return readings.isNotEmpty() && shouldHideBadge() && readings.all { reading -> reading.updatedAt == null }
    }
}