package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Snapshot
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.TimeRange

internal data class CryptoChartFrame(val points: List<Point>, val range: TimeRange, val scale: CryptoChartScale) {
    fun pointAt(fraction: Float): Point? {
        val timestamp = range.startMillis + ((range.endMillis - range.startMillis) * fraction.coerceIn(0f, 1f)).toLong()
        return priceAt(timestamp)?.let { Point(timestamp, it) }
    }

    /** The price the drawn curve has at a moment; none in a gap or outside the line. */
    fun priceAt(timestamp: Long): Double? {
        val found = points.binarySearchBy(timestamp) { it.timestampMillis }
        if (found >= 0) return points[found].price
        val next = -found - 1
        if (next == 0 || next == points.size || points[next].isSegmentStart) return null
        // The curve between two points is shaped by one more point on each side, where the line goes on.
        var start = next - 1
        if (start > 0 && !points[start].isSegmentStart) start--
        var end = next + 1
        if (end < points.size && !points[end].isSegmentStart) end++
        return CryptoLineCurve.valueAt(timestamp, points.subList(start, end))
    }

    companion object {
        fun from(snapshot: Snapshot): CryptoChartFrame = from(
            points = snapshot.points,
            range = snapshot.range,
            target = snapshot.targetPrice,
            minimumPriceSpan = snapshot.minimumPriceSpan,
        )

        fun from(
            points: List<Point>,
            range: TimeRange,
            target: Double?,
            minimumPriceSpan: Double = 0.0,
            shape: CryptoLineShape = CryptoLineShape.Smooth,
        ): CryptoChartFrame {
            val visible = shape.points(points, range)
            return CryptoChartFrame(visible, range, CryptoChartScale.fitted(visible, target, minimumPriceSpan))
        }
    }
}

/** Display-only interpolation. The resulting prices must never be used for orders or settlement. */
internal class CryptoChartAnimator(private val shape: CryptoLineShape = CryptoLineShape.Smooth) {
    private val priceScale = CryptoPriceScale()
    private var previousInput: List<Point>? = null
    private var transitionFrom: CryptoChartFrame? = null
    private var lastFrame: CryptoChartFrame? = null
    private var transitionStartedAt = 0L
    private var quotedUntilMillis: Long? = null
    private var minimumPriceSpan = 0.0

    fun frame(
        points: List<Point>,
        range: TimeRange,
        target: Double?,
        frameMillis: Long,
        motionScale: Float,
        minimumPriceSpan: Double = 0.0,
    ): CryptoChartFrame {
        this.minimumPriceSpan = minimumPriceSpan
        if (previousInput !== points) {
            previousInput?.let { previous ->
                advance(
                    points = previous,
                    range = range,
                    target = target,
                    frameMillis = frameMillis,
                    motionScale = motionScale,
                )
            }
            transitionFrom = lastFrame
            transitionStartedAt = frameMillis
            quotedUntilMillis = previousInput?.lastOrNull()?.timestampMillis
            previousInput = points
        }
        return advance(
            points = points,
            range = range,
            target = target,
            frameMillis = frameMillis,
            motionScale = motionScale,
        )
    }

    private fun advance(
        points: List<Point>,
        range: TimeRange,
        target: Double?,
        frameMillis: Long,
        motionScale: Float,
    ): CryptoChartFrame {
        val raw = shape.points(points, range)
        val hasMotion = motionScale > 0f && raw.isNotEmpty() && lastFrame?.points?.isNotEmpty() == true
        val visible = if (hasMotion) {
            val fraction = ((frameMillis - transitionStartedAt) / (TRANSITION_MILLIS * motionScale)).coerceIn(0f, 1f)
            interpolate(points = points, raw = raw, range = range, fraction = fraction)
        } else {
            raw
        }
        if (!hasMotion) transitionFrom = null
        val scale = if (visible.isEmpty()) {
            priceScale.reset()
            CryptoChartScale.fitted(visible, target, minimumPriceSpan)
        } else {
            val shown = priceScale.update(
                minValue = visible.minOf { it.price },
                maxValue = visible.maxOf { it.price },
                minimumSpan = minimumPriceSpan,
                nowMillis = frameMillis,
                motionScale = if (hasMotion) motionScale else 0f,
            )
            CryptoChartScale(
                min = shown.start,
                max = shown.endInclusive,
                step = requireNotNull(priceScale.step),
                fadingStep = priceScale.fadingStep,
                stepProgress = priceScale.stepProgress.toFloat(),
            )
        }
        return CryptoChartFrame(points = visible, range = range, scale = scale).also { lastFrame = it }
    }

    private fun interpolate(points: List<Point>, raw: List<Point>, range: TimeRange, fraction: Float): List<Point> {
        val source = transitionFrom ?: return raw
        if (fraction >= 1f) return raw
        val oldTip = source.points.lastOrNull() ?: return raw
        val newTip = raw.lastOrNull() ?: return raw
        // The old head may stand past its last quote, so a gap is told by that quote, not by the head.
        val quotedUntil = quotedUntilMillis ?: oldTip.timestampMillis
        if (raw.any { it.isSegmentStart && it.timestampMillis > quotedUntil }) return raw

        val isHeadTravelling = points.priceAt(oldTip.timestampMillis) != null &&
            newTip.timestampMillis > oldTip.timestampMillis &&
            oldTip.timestampMillis >= range.startMillis
        val visible = if (isHeadTravelling) {
            val travelled = ((newTip.timestampMillis - oldTip.timestampMillis) * fraction).toLong()
            points.upTo(tipTime = oldTip.timestampMillis + travelled, range = range)
        } else {
            raw
        }
        return visible.map { point ->
            // Past its head the old line is taken as flat, or a quote that comes late would make the head jump.
            val before = source.priceAt(point.timestampMillis)
                ?: oldTip.price.takeIf { point.timestampMillis > oldTip.timestampMillis }
            if (before == null) point else point.copy(price = before + (point.price - before) * fraction)
        }
    }

    private fun List<Point>.upTo(tipTime: Long, range: TimeRange): List<Point> = if (tipTime == range.startMillis) {
        listOfNotNull(priceAt(tipTime))
    } else {
        shape.points(this, range.copy(endMillis = tipTime))
    }
}

internal fun cryptoRenderTime(nowMillis: Long, delayMillis: Long, freezeAtMillis: Long?): Long =
    (nowMillis - delayMillis).coerceAtMost(freezeAtMillis ?: Long.MAX_VALUE)

private const val TRANSITION_MILLIS = 250f