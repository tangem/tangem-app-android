package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.TimeRange
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.round

/**
 * @property step the distance between grid lines, which stand on its multiples
 * @property fadingStep the step the grid is leaving while it changes
 * @property stepProgress how far the grid has come from [fadingStep] to [step], from 0 to 1
 */
internal data class CryptoChartScale(
    val min: Double,
    val max: Double,
    val step: Double,
    val fadingStep: Double? = null,
    val stepProgress: Float = 1f,
) {
    val fractionDigits: Int get() = CryptoPriceScale.fractionDigits(step)

    fun y(price: Double): Float = if (max > min) ((max - price) / (max - min)).toFloat() else MIDDLE

    /** Grid values with their opacity: lines both steps share stay, the rest cross-fade. */
    inline fun forEachTick(action: (value: Double, fractionDigits: Int, alpha: Float) -> Unit) {
        val digits = fractionDigits
        forEachMultiple(of = step) { value ->
            val isShared = fadingStep?.let { isMultiple(value, of = it) } != false
            action(value, digits, if (isShared) 1f else stepProgress)
        }
        val fading = fadingStep ?: return
        val fadingDigits = CryptoPriceScale.fractionDigits(fading)
        forEachMultiple(of = fading) { value ->
            if (!isMultiple(value, of = step)) action(value, fadingDigits, 1f - stepProgress)
        }
    }

    inline fun forEachMultiple(of: Double, action: (Double) -> Unit) {
        val first = ceil(min / of - TICK_TOLERANCE)
        val count = floor(max / of + TICK_TOLERANCE) - first
        // Written so that a step of zero or NaN, and bounds too large to count, leave the loop empty.
        if (of > 0 && count >= 0 && count <= MAXIMUM_TICK_COUNT) {
            for (index in 0..count.toInt()) action((first + index) * of)
        }
    }

    companion object {
        const val TICK_TOLERANCE = 1e-6
        const val MAXIMUM_TICK_COUNT = 64
        const val MIDDLE = 0.5f

        /** The scale at rest: with no price to show it stands around the target. */
        fun fitted(points: List<Point>, target: Double?, minimumSpan: Double): CryptoChartScale {
            val low = points.minOfOrNull { it.price } ?: target ?: 0.0
            val high = points.maxOfOrNull { it.price } ?: low
            val fit = CryptoPriceScale.fitted(
                minValue = low,
                maxValue = high,
                minimumSpan = minimumSpan,
                minimumStep = CryptoPriceScale.minimumStepFor(high),
            )
            return CryptoChartScale(min = fit.range.start, max = fit.range.endInclusive, step = fit.step)
        }

        fun isMultiple(value: Double, of: Double): Boolean {
            val ratio = value / of
            return abs(ratio - round(ratio)) < TICK_TOLERANCE
        }
    }
}

internal fun TimeRange.x(timestamp: Long): Float =
    ((timestamp - startMillis).toDouble() / (endMillis - startMillis)).toFloat()

internal fun List<Point>.priceAt(timestamp: Long): Point? {
    val index = binarySearchBy(timestamp) { it.timestampMillis }
    if (index >= 0) return this[index]
    val upper = -index - 1
    if (upper == 0 || upper == size || this[upper].isSegmentStart) return null
    val left = this[upper - 1]
    val right = this[upper]
    val fraction = (timestamp - left.timestampMillis).toDouble() / (right.timestampMillis - left.timestampMillis)
    return Point(timestamp, left.price + (right.price - left.price) * fraction)
}

/**
 * Clips to actual observations and interpolates only inside continuous segments. Past the latest quote the line
 * holds its price for [HEAD_REACH_MILLIS], as the iOS chart does, so the head stays at the edge between quotes.
 */
internal fun List<Point>.visiblePoints(range: TimeRange): List<Point> {
    fun insertion(timestamp: Long): Int {
        val index = binarySearchBy(timestamp) { it.timestampMillis }
        return if (index >= 0) index else -index - 1
    }
    val start = insertion(range.startMillis)
    val end = insertion(range.endMillis)
    val leading = (priceAt(range.startMillis) ?: heldAt(range.startMillis))
        .takeIf { getOrNull(start)?.timestampMillis != range.startMillis }
    val trailing = priceAt(range.endMillis)
        ?: heldAt(min(range.endMillis, (lastOrNull()?.timestampMillis ?: 0L) + HEAD_REACH_MILLIS))
            ?.takeIf { it.timestampMillis > range.startMillis }
    return buildList {
        leading?.let(::add)
        addAll(this@visiblePoints.subList(start, end))
        trailing?.let(::add)
    }
}

private fun List<Point>.heldAt(timestamp: Long): Point? {
    val latest = lastOrNull() ?: return null
    val isHeld = timestamp > latest.timestampMillis && timestamp <= latest.timestampMillis + HEAD_REACH_MILLIS
    return if (isHeld) Point(timestamp, latest.price) else null
}

private const val HEAD_REACH_MILLIS = 5_000L