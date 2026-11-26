package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.TimeRange

/** How the quotes of a time range become the points the line is drawn through. */
internal fun interface CryptoLineShape {

    fun points(quotes: List<Point>, range: TimeRange): List<Point>

    companion object {
        private const val SMOOTHING_LEAD_MILLIS = 5_000L
        private const val MAXIMUM_SMOOTHED_POINTS = 1_024

        /** The quotes as they are, joined by the curve. */
        val Raw = CryptoLineShape { quotes, range -> quotes.visiblePoints(range) }

        /**
         * The quotes smoothed anew for every range, as the iOS chart does. The head is the end of the fit and so
         * keeps its price exactly: a quote from beyond the range cannot move it. The fit starts a little before
         * the range, which keeps the fixed start out of sight.
         */
        val Smooth = CryptoLineShape { quotes, range ->
            val lead = range.copy(startMillis = range.startMillis - SMOOTHING_LEAD_MILLIS)
            val fitted = quotes.visiblePoints(lead)
            // At such a density there is no staircase left to hide, and a fit per point would cost more than a frame.
            if (fitted.size > MAXIMUM_SMOOTHED_POINTS) {
                quotes.visiblePoints(range)
            } else {
                CryptoLineCurve.smoothRuns(fitted).from(range.startMillis)
            }
        }

        private fun List<Point>.from(startMillis: Long): List<Point> {
            val first = indexOfFirst { it.timestampMillis >= startMillis }
            if (first <= 0) return if (first == 0) this else emptyList()
            val leading = priceAt(startMillis).takeIf { this[first].timestampMillis != startMillis }
            return listOfNotNull(leading) + subList(first, size)
        }
    }
}