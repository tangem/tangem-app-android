package com.tangem.features.polymarket.impl.common.ui.cryptochart

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/**
 * The price range of a live chart, as the iOS chart keeps it: fitted to round grid steps, left alone while the
 * prices stay well inside it, and eased towards a new fit when they do not. The grid is twice as dense as on iOS.
 */
internal class CryptoPriceScale {

    private var fit: Fit? = null
    private var displayed: ClosedFloatingPointRange<Double>? = null
    private var drawnStep: Double? = null
    private var previousStep: Double? = null
    private var stepFade = 1.0
    private var updatedAtMillis: Long? = null

    /** The range the scale is easing towards. */
    val goal: ClosedFloatingPointRange<Double>? get() = fit?.range

    /** The step of the grid as drawn now; coarser than the goal's while the range is still far wider than it. */
    val step: Double? get() = drawnStep

    /** The step the grid is leaving, while its lines are still fading out. */
    val fadingStep: Double? get() = previousStep.takeIf { stepFade < 1 }

    /** How far the grid has come from [fadingStep] to [step], from 0 to 1. */
    val stepProgress: Double get() = stepFade

    /**
     * @param motionScale the system's animation scale; 0 shows the fit at once
     * @return the range to draw, which always holds both values
     */
    fun update(
        minValue: Double,
        maxValue: Double,
        minimumSpan: Double,
        nowMillis: Long,
        motionScale: Float,
    ): ClosedFloatingPointRange<Double> {
        val minimumStep = minimumStepFor(maxValue)
        val elapsed = updatedAtMillis?.takeIf { motionScale > 0f }?.let { since ->
            ((nowMillis - since) / (MILLIS_PER_SECOND * motionScale)).coerceIn(0.0, MAXIMUM_EASING_STEP)
        }
        val current = fit
        val isHeld = current?.holds(
            minValue = minValue,
            maxValue = maxValue,
            minimumSpan = minimumSpan,
            minimumStep = minimumStep,
        ) == true
        val target = current?.takeIf { isHeld } ?: fitted(
            minValue = minValue,
            maxValue = maxValue,
            minimumSpan = minimumSpan,
            minimumStep = minimumStep,
        )
        val eased = displayed?.takeIf { elapsed != null }?.let { previous ->
            val progress = 1 - exp(-(elapsed ?: 0.0) / EASING_TIME)
            val lower = previous.start + (target.range.start - previous.start) * progress
            val upper = previous.endInclusive + (target.range.endInclusive - previous.endInclusive) * progress
            lower..upper
        } ?: target.range
        val shown = min(eased.start, minValue)..max(eased.endInclusive, maxValue)

        val stepToDraw = stepFor(shown = shown, goalStep = target.step, minimumStep = minimumStep)
        val drawn = drawnStep
        if (drawn != null && drawn != stepToDraw) {
            previousStep = drawn
            stepFade = 0.0
        }
        stepFade = if (elapsed == null) 1.0 else min(stepFade + elapsed / STEP_FADE_DURATION, 1.0)

        fit = target
        displayed = shown
        drawnStep = stepToDraw
        updatedAtMillis = nowMillis
        return shown
    }

    /** Forgets what was shown, so the next prices are fitted from scratch. */
    fun reset() {
        fit = null
        displayed = null
        drawnStep = null
        previousStep = null
        stepFade = 1.0
        updatedAtMillis = null
    }

    /**
     * A range that is still easing down to a much narrower goal would be crowded with the goal's grid, so it is
     * drawn with the finest round step that keeps the lines apart.
     */
    private fun stepFor(shown: ClosedFloatingPointRange<Double>, goalStep: Double, minimumStep: Double): Double {
        val span = shown.endInclusive - shown.start
        var step = goalStep
        while (span.isFinite() && span / step > MAXIMUM_LINES_IN_TRANSIT) step = nextNiceStep(step, minimumStep)
        return step
    }

    data class Fit(val range: ClosedFloatingPointRange<Double>, val step: Double) {

        /** The fit is kept while the values are away from its edges, near its middle and fill enough of it. */
        fun holds(minValue: Double, maxValue: Double, minimumSpan: Double, minimumStep: Double): Boolean {
            val span = range.endInclusive - range.start
            val margin = span * EDGE_MARGIN_RATIO
            val isInside = minValue >= range.start + margin && maxValue <= range.endInclusive - margin
            val offCentre = abs(minValue + maxValue - (range.start + range.endInclusive)) / 2
            val wanted = fitted(
                minValue = minValue,
                maxValue = maxValue,
                minimumSpan = minimumSpan,
                minimumStep = minimumStep,
            ).range
            val isTooLoose = wanted.endInclusive - wanted.start < span * SHRINK_RATIO
            val isWideEnough = span >= minimumSpan
            return isInside && offCentre <= span * CENTRE_TOLERANCE_RATIO && !isTooLoose && isWideEnough
        }
    }

    companion object {
        const val MAXIMUM_INTERVALS = 10

        private const val MAXIMUM_LINES_IN_TRANSIT = 2 * MAXIMUM_INTERVALS
        private const val PADDING_RATIO = 0.15
        private const val EDGE_MARGIN_RATIO = 0.04
        private const val CENTRE_TOLERANCE_RATIO = 0.2
        private const val SHRINK_RATIO = 0.5
        private const val EASING_TIME = 0.3
        private const val MAXIMUM_EASING_STEP = 0.1
        private const val STEP_FADE_DURATION = 0.3
        private const val MILLIS_PER_SECOND = 1_000.0
        private const val TOLERANCE = 1e-9
        private const val MAXIMUM_FRACTION_DIGITS = 12
        private const val FRACTION_TOLERANCE = 0.000_001
        private const val DECIMAL_BASE = 10.0
        private const val COARSE_MINIMUM_STEP = 0.01
        private const val FINE_MINIMUM_STEP = 0.0001
        private const val TINY_PRICE_DIGITS = 3
        private const val SMALLEST_STEP = 1e-12
        private val MANTISSAS = doubleArrayOf(1.0, 2.0, 2.5, 5.0, 10.0)

        /**
         * Prices of a unit and more are read to cents, smaller ones need two more digits. Below a cent, where the
         * iOS scale has nothing to show, the step keeps four significant digits of the price.
         */
        fun minimumStepFor(value: Double): Double {
            val magnitude = abs(value)
            return when {
                magnitude >= 1 -> COARSE_MINIMUM_STEP
                magnitude >= COARSE_MINIMUM_STEP || magnitude == 0.0 -> FINE_MINIMUM_STEP
                else -> max(DECIMAL_BASE.pow(floor(log10(magnitude)) - TINY_PRICE_DIGITS), SMALLEST_STEP)
            }
        }

        /** A range of at most [MAXIMUM_INTERVALS] round steps around the values; prices never go below zero. */
        fun fitted(minValue: Double, maxValue: Double, minimumSpan: Double, minimumStep: Double): Fit {
            val span = max(max(maxValue - minValue, minimumSpan), minimumStep * MAXIMUM_INTERVALS)
            val middle = (minValue + maxValue) / 2
            val half = span / 2 * (1 + 2 * PADDING_RATIO)
            val lower = min(middle - half, minValue)
            val upper = max(middle + half, maxValue)

            var step = niceStep(atLeast = (upper - lower) / MAXIMUM_INTERVALS, minimum = minimumStep)
            while (intervals(lower, upper, step) > MAXIMUM_INTERVALS) step = nextNiceStep(step, minimumStep)

            val alignedLower = floor(lower / step + TOLERANCE) * step
            val alignedUpper = ceil(upper / step - TOLERANCE) * step
            val floorAtZero = if (minValue >= 0) max(alignedLower, 0.0) else alignedLower
            return Fit(range = floorAtZero..alignedUpper, step = step)
        }

        /** The finest step the scale can pick for prices with this [minimumSpan]. */
        fun smallestTickStep(minimumSpan: Double, minimumStep: Double): Double {
            if (minimumSpan <= 0) return minimumStep
            val span = minimumSpan * (1 + 2 * PADDING_RATIO)
            return niceStep(atLeast = span / MAXIMUM_INTERVALS, minimum = minimumStep)
        }

        /** The most fraction digits a label of this scale can need, whatever step it settles on. */
        fun axisFractionDigits(minimumSpan: Double, minimumStep: Double): Int {
            val smallest = smallestTickStep(minimumSpan, minimumStep)
            var step = smallest
            var digits = fractionDigits(step)
            while (step < smallest * DECIMAL_BASE) {
                step = nextNiceStep(step, minimumStep)
                digits = max(digits, fractionDigits(step))
            }
            return digits
        }

        fun fractionDigits(step: Double): Int = (0..MAXIMUM_FRACTION_DIGITS).firstOrNull { digits ->
            val scaled = step * DECIMAL_BASE.pow(digits)
            round(scaled) >= 1 && abs(scaled - round(scaled)) < FRACTION_TOLERANCE
        } ?: MAXIMUM_FRACTION_DIGITS

        fun niceStep(atLeast: Double, minimum: Double): Double {
            if (atLeast <= minimum) return minimum
            val magnitude = DECIMAL_BASE.pow(floor(log10(atLeast)))
            return MANTISSAS.map { it * magnitude }
                .firstOrNull { it >= atLeast * (1 - TOLERANCE) && isAllowed(it, minimum) }
                ?: DECIMAL_BASE * magnitude
        }

        fun nextNiceStep(after: Double, minimum: Double): Double {
            val magnitude = DECIMAL_BASE.pow(floor(log10(after) + TOLERANCE))
            return MANTISSAS.map { it * magnitude }
                .firstOrNull { it > after * (1 + TOLERANCE) && isAllowed(it, minimum) }
                ?: DECIMAL_BASE * magnitude
        }

        private fun intervals(lower: Double, upper: Double, step: Double): Int =
            (ceil(upper / step - TOLERANCE) - floor(lower / step + TOLERANCE)).toInt()

        /** A step may not need more fraction digits than the smallest one does. */
        private fun isAllowed(step: Double, minimum: Double): Boolean =
            step >= minimum * (1 - TOLERANCE) && fractionDigits(step) <= fractionDigits(minimum)
    }
}