package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sign

/**
 * The shape of the price line, as the iOS chart draws it: quotes smoothed by a local fit, then joined by a curve
 * that passes through every point and never overshoots two neighbours. Works on one continuous run of points.
 */
internal object CryptoLineCurve {

    const val SMOOTHING_SIGMA_MILLIS = 1_500.0
    const val SMOOTHING_ANCHOR_MILLIS = 3_000.0

    private const val KERNEL_REACH = 3.0
    private const val SMOOTHSTEP_CUBIC = 3.0
    private const val DEGENERATE_FIT_SHARE = 1e-9

    /**
     * Each price becomes the value of a straight line fitted to its neighbours under a Gaussian weight of
     * [sigmaMillis]: the steps of a quote feed turn into a ramp, while a move that has settled stays. The first
     * and the last prices are kept exactly, their correction fading out over [anchorMillis] from each end.
     */
    fun smooth(
        points: List<Point>,
        sigmaMillis: Double = SMOOTHING_SIGMA_MILLIS,
        anchorMillis: Double = SMOOTHING_ANCHOR_MILLIS,
    ): List<Point> {
        if (sigmaMillis <= 0 || anchorMillis <= 0 || points.size <= 2) return points
        val first = points.first()
        val last = points.last()
        val span = min(anchorMillis, (last.timestampMillis - first.timestampMillis) / 2.0)
        val firstResidual = first.price - localFit(index = 0, points = points, sigmaMillis = sigmaMillis)
        val lastResidual = last.price - localFit(index = points.lastIndex, points = points, sigmaMillis = sigmaMillis)
        return points.mapIndexed { index, point ->
            val firstWeight = anchorWeight(distance = point.timestampMillis - first.timestampMillis, span = span)
            val lastWeight = anchorWeight(distance = last.timestampMillis - point.timestampMillis, span = span)
            if (firstWeight >= 1 || lastWeight >= 1) {
                point
            } else {
                val fitted = localFit(index = index, points = points, sigmaMillis = sigmaMillis) +
                    firstResidual * firstWeight + lastResidual * lastWeight
                // A fit can dip under a steep fall to zero or overflow on absurd prices: neither is a price.
                if (fitted.isFinite()) point.copy(price = fitted.coerceAtLeast(0.0)) else point
            }
        }
    }

    /** [smooth] for a line with known gaps: no price reaches across a point that starts a segment. */
    fun smoothRuns(points: List<Point>): List<Point> {
        if (points.none { it.isSegmentStart }) return smooth(points)
        val result = ArrayList<Point>(points.size)
        var start = 0
        for (index in 1..points.size) {
            if (index == points.size || points[index].isSegmentStart) {
                result += smooth(points.subList(start, index))
                start = index
            }
        }
        return result
    }

    /** The curve's price at a moment; flat outside the points. */
    fun valueAt(timestampMillis: Long, points: List<Point>): Double? {
        val nextIndex = points.firstIndex { it > timestampMillis }
        if (nextIndex >= points.size) return points.lastOrNull()?.price
        if (nextIndex == 0) return points.first().price

        val previous = points[nextIndex - 1]
        val next = points[nextIndex]
        val span = (next.timestampMillis - previous.timestampMillis).toDouble()
        if (span <= 0) return next.price
        val progress = ((timestampMillis - previous.timestampMillis) / span).coerceIn(0.0, 1.0)
        val startSlope = tangent(index = nextIndex - 1, points = points) * span
        val endSlope = tangent(index = nextIndex, points = points) * span
        val inverse = 1 - progress
        val squared = progress * progress
        return previous.price * (1 + 2 * progress) * inverse * inverse +
            startSlope * progress * inverse * inverse +
            next.price * smoothstep(progress) +
            endSlope * squared * (progress - 1)
    }

    /**
     * The curve's slope at a point, in price per millisecond. It is zero at a peak or a trough and is held down
     * between two unequal slopes, which is what keeps the curve inside the prices it joins.
     */
    fun tangent(index: Int, points: List<Point>): Double {
        if (points.size < 2 || index !in points.indices) return 0.0
        if (index == 0) return secant(from = 0, points = points)
        if (index == points.lastIndex) return secant(from = index - 1, points = points)

        val before = secant(from = index - 1, points = points)
        val after = secant(from = index, points = points)
        if (before * after <= 0) return 0.0

        val spanBefore = (points[index].timestampMillis - points[index - 1].timestampMillis).toDouble()
        val spanAfter = (points[index + 1].timestampMillis - points[index].timestampMillis).toDouble()
        val parabolic = (before * spanAfter + after * spanBefore) / (spanBefore + spanAfter)
        return 2 * minOf(abs(before), abs(after), abs(parabolic) / 2) * sign(before)
    }

    private fun localFit(index: Int, points: List<Point>, sigmaMillis: Double): Double {
        val centre = points[index].timestampMillis
        val base = points[index].price
        val reach = (sigmaMillis * KERNEL_REACH).toLong()
        var cursor = points.firstIndex { it >= centre - reach }
        var weightSum = 0.0
        var offsetSum = 0.0
        var offsetSquareSum = 0.0
        var valueSum = 0.0
        var offsetValueSum = 0.0
        while (cursor < points.size && points[cursor].timestampMillis <= centre + reach) {
            val offset = (points[cursor].timestampMillis - centre).toDouble()
            val normalized = offset / sigmaMillis
            val weight = exp(-normalized * normalized / 2)
            val value = points[cursor].price - base
            weightSum += weight
            offsetSum += weight * offset
            offsetSquareSum += weight * offset * offset
            valueSum += weight * value
            offsetValueSum += weight * offset * value
            cursor++
        }
        val determinant = weightSum * offsetSquareSum - offsetSum * offsetSum
        return when {
            weightSum <= 0 -> base
            determinant <= DEGENERATE_FIT_SHARE * weightSum * offsetSquareSum -> base + valueSum / weightSum
            else -> base + (valueSum * offsetSquareSum - offsetSum * offsetValueSum) / determinant
        }
    }

    private fun anchorWeight(distance: Long, span: Double): Double {
        if (span <= 0) return if (distance > 0) 0.0 else 1.0
        return 1 - smoothstep((distance / span).coerceIn(0.0, 1.0))
    }

    /** Rises from 0 to 1 with no slope at either end. */
    private fun smoothstep(share: Double): Double = share * share * (SMOOTHSTEP_CUBIC - 2 * share)

    private fun secant(from: Int, points: List<Point>): Double {
        val span = points[from + 1].timestampMillis - points[from].timestampMillis
        return if (span > 0) (points[from + 1].price - points[from].price) / span else 0.0
    }

    /** The first index whose moment answers yes, for a question that turns from no to yes along the list. */
    private inline fun List<Point>.firstIndex(isReached: (Long) -> Boolean): Int {
        var lower = 0
        var upper = size
        while (lower < upper) {
            val middle = (lower + upper) / 2
            if (isReached(this[middle].timestampMillis)) upper = middle else lower = middle + 1
        }
        return lower
    }
}