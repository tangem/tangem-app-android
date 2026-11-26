package com.tangem.features.polymarket.impl.common.ui.cryptochart

/** Where the time labels stand: on round moments that travel with the line, as on the iOS chart. */
internal object CryptoTimeAxis {

    const val MAXIMUM_LABELS = 64

    private const val MILLIS_PER_SECOND = 1_000L

    /** The first six are the steps of the iOS chart; the rest serve windows longer than its two minutes. */
    private val STEPS_SECONDS = longArrayOf(
        5, 10, 15, 20, 30, 60, 120, 300, 600, 900, 1_800, 3_600, 7_200, 10_800, 21_600, 43_200, 86_400,
    )

    /** The densest step whose labels keep [minimumGap] between them; the widest one when none does. */
    fun stepMillis(plotWidth: Float, visibleMillis: Long, labelWidth: Float, minimumGap: Float): Long {
        val widest = STEPS_SECONDS.last() * MILLIS_PER_SECOND
        if (plotWidth <= 0 || visibleMillis <= 0) return widest
        val pixelsPerMilli = plotWidth / visibleMillis
        val fitting = STEPS_SECONDS.firstOrNull { it * MILLIS_PER_SECOND * pixelsPerMilli >= labelWidth + minimumGap }
        return fitting?.times(MILLIS_PER_SECOND) ?: widest
    }

    /** The first multiple of the step at or after the start. */
    fun firstTick(startMillis: Long, stepMillis: Long): Long = -Math.floorDiv(-startMillis, stepMillis) * stepMillis

    /**
     * A label fades out with the part of it that has slid past the plot's start, and fades in over
     * [fadeInDistance] as it arrives at the plot's end.
     */
    fun labelAlpha(centerX: Float, labelWidth: Float, plotWidth: Float, fadeInDistance: Float): Float {
        if (centerX < 0 || centerX > plotWidth) return 0f
        val leaving = if (labelWidth > 0) centerX / (labelWidth / 2) else 1f
        val arriving = if (fadeInDistance > 0) (plotWidth - centerX) / fadeInDistance else 1f
        return minOf(leaving, arriving).coerceIn(0f, 1f)
    }
}