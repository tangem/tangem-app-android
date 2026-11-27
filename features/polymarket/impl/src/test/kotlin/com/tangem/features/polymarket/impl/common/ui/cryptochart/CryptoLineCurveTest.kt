package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.google.common.truth.Truth.assertThat
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.math.abs
import kotlin.math.roundToInt

internal class CryptoLineCurveTest {

    @Nested
    inner class Curve {

        @Test
        fun `GIVEN points WHEN reading the curve at each of them THEN it passes through every one`() {
            // Arrange
            val points = points(3.0, 5.0, 4.0, 4.0, 9.0, 1.0)

            // Act
            val values = points.map { CryptoLineCurve.valueAt(it.timestampMillis, points) }

            // Assert
            assertThat(values).isEqualTo(points.map { it.price })
        }

        @Test
        fun `GIVEN a moment outside the points WHEN reading the curve THEN it is flat there`() {
            // Arrange
            val points = points(3.0, 5.0, 7.0)

            // Act
            val before = CryptoLineCurve.valueAt(START - 5_000, points)
            val after = CryptoLineCurve.valueAt(START + 50_000, points)
            val ofNothing = CryptoLineCurve.valueAt(START, emptyList())

            // Assert
            assertThat(before).isEqualTo(3.0)
            assertThat(after).isEqualTo(7.0)
            assertThat(ofNothing).isNull()
        }

        @Test
        fun `GIVEN rising points WHEN sampling the curve THEN it never falls`() {
            // Arrange
            val points = points(1.0, 1.1, 4.0, 4.0, 4.2, 9.0, 9.5, 20.0)

            // Act
            val samples = sample(points)

            // Assert
            assertThat(samples.zipWithNext().all { (earlier, later) -> earlier <= later + TOLERANCE }).isTrue()
        }

        @Test
        fun `GIVEN uneven points WHEN sampling between two of them THEN the curve stays within their prices`() {
            // Arrange
            val points = points(5.0, 9.0, 2.0, 2.5, 8.0, 8.0, 1.0, 6.0)

            // Act
            val isWithin = points.zipWithNext().flatMap { (previous, next) ->
                val lowest = minOf(previous.price, next.price) - TOLERANCE
                val highest = maxOf(previous.price, next.price) + TOLERANCE
                (0..20).map { step ->
                    val value = CryptoLineCurve.valueAt(previous.timestampMillis + step * 50L, points)
                    value != null && value >= lowest && value <= highest
                }
            }

            // Assert
            assertThat(isWithin).doesNotContain(false)
            assertThat(isWithin).hasSize(147)
        }

        @Test
        fun `GIVEN a steady rise and a peak WHEN taking tangents THEN the rise keeps its slope and the peak is flat`() {
            // Act
            val insideRise = CryptoLineCurve.tangent(index = 2, points = points(0.0, 1.0, 2.0, 3.0, 4.0))
            val atPeak = CryptoLineCurve.tangent(index = 1, points = points(0.0, 2.0, 1.0))

            // Assert
            assertThat(insideRise).isWithin(TOLERANCE).of(1.0 / STEP_MILLIS)
            assertThat(atPeak).isEqualTo(0.0)
        }
    }

    @Nested
    inner class Smooth {

        @Test
        fun `GIVEN jagged points WHEN smoothing THEN the moments and both end prices are kept exactly`() {
            // Arrange
            val points = points(4.0, 9.0, 1.0, 7.0, 3.0, 8.0, 2.0, 6.0)

            // Act
            val smoothed = CryptoLineCurve.smooth(points)

            // Assert
            assertThat(smoothed.map { it.timestampMillis }).isEqualTo(points.map { it.timestampMillis })
            assertThat(smoothed.first()).isEqualTo(points.first())
            assertThat(smoothed.last()).isEqualTo(points.last())
        }

        @Test
        fun `GIVEN a constant line WHEN smoothing THEN it stays constant`() {
            // Arrange
            val points = points(*DoubleArray(30) { 42.0 })

            // Act
            val smoothed = CryptoLineCurve.smooth(points)

            // Assert
            assertThat(smoothed.all { abs(it.price - 42) < TOLERANCE }).isTrue()
            assertThat(sample(smoothed).all { abs(it - 42) < TOLERANCE }).isTrue()
        }

        @Test
        fun `GIVEN a staircase WHEN smoothing THEN it becomes a near-straight rising ramp`() {
            // Arrange
            val points = points(*DoubleArray(60) { (it / 2).toDouble() })

            // Act
            val middle = CryptoLineCurve.smooth(points).subList(10, 50)
            val residuals = middle.map { it.price - ((it.timestampMillis - START) / 1_000.0 / 2 - 0.25) }

            // Assert
            assertThat(residuals.all { abs(it) < 0.02 }).isTrue()
            assertThat(middle.map { it.price }).isInStrictOrder()
        }

        @Test
        fun `GIVEN a move that has settled WHEN smoothing THEN both levels are kept`() {
            // Arrange
            val points = points(*DoubleArray(40) { if (it < 20) 100.0 else 110.0 })

            // Act
            val smoothed = CryptoLineCurve.smooth(points)

            // Assert
            assertThat(smoothed[10].price).isWithin(TOLERANCE).of(100.0)
            assertThat(smoothed[30].price).isWithin(TOLERANCE).of(110.0)
            assertThat(smoothed[19].price).isGreaterThan(100.0)
            assertThat(smoothed[20].price).isLessThan(110.0)
        }

        @ParameterizedTest
        @ValueSource(longs = [50, 300, 700])
        fun `GIVEN a noisy staircase with a head WHEN smoothing THEN the line bends no harder at the head`(
            headGapMillis: Long,
        ) {
            // Arrange
            val noise = doubleArrayOf(0.6, -0.9, 0.3, 1.0, -0.4, -1.0, 0.8, -0.2, 0.5, -0.7)
            val quotes = points(*DoubleArray(40) { 5 + (it / 3) + noise[it % noise.size] })
            val headMillis = START + 39_000 + headGapMillis
            val head = Point(headMillis, requireNotNull(CryptoLineCurve.valueAt(headMillis, quotes)))

            // Act
            val smoothed = CryptoLineCurve.smooth(quotes + head)
            val headBend = maximumBend(smoothed, from = headMillis - 4_000, to = headMillis)
            val insideBend = maximumBend(smoothed, from = START + 15_000, to = START + 25_000)

            // Assert
            assertThat(smoothed.last()).isEqualTo(head)
            assertThat(headBend).isAtMost(insideBend * 1.5)
        }

        @Test
        fun `GIVEN two points WHEN smoothing THEN they are left as they are`() {
            // Arrange
            val points = points(1.0, 2.0)

            // Act
            val smoothed = CryptoLineCurve.smooth(points)

            // Assert
            assertThat(smoothed).isEqualTo(points)
        }

        @Test
        fun `GIVEN a price too large for the fit WHEN smoothing THEN the quotes stay finite`() {
            // Arrange
            val points = points(0.0, 1e302, 0.0)

            // Act
            val smoothed = CryptoLineCurve.smooth(points)

            // Assert
            assertThat(smoothed.all { it.price.isFinite() }).isTrue()
        }

        @Test
        fun `GIVEN a fall to zero WHEN smoothing THEN no price goes below zero`() {
            // Arrange
            val points = points(*DoubleArray(30) { if (it < 15) 10.0 else 0.0 })

            // Act
            val smoothed = CryptoLineCurve.smooth(points)

            // Assert
            assertThat(smoothed.minOf { it.price }).isAtLeast(0.0)
        }

        @Test
        fun `GIVEN a point that starts a segment WHEN smoothing THEN it still starts one`() {
            // Arrange
            val points = points(4.0, 9.0, 1.0, 7.0, 3.0, 8.0, 2.0, 6.0)
                .mapIndexed { index, point -> point.copy(isSegmentStart = index == 4) }

            // Act
            val smoothed = CryptoLineCurve.smooth(points)

            // Assert
            assertThat(smoothed.map { it.isSegmentStart }).isEqualTo(points.map { it.isSegmentStart })
        }
    }

    @Nested
    inner class SmoothRuns {

        @Test
        fun `GIVEN a line with a gap WHEN smoothing its runs THEN no price reaches across the gap`() {
            // Arrange
            val before = points(4.0, 9.0, 1.0, 7.0, 3.0, 8.0)
            val after = points(50.0, 20.0, 60.0, 30.0, 70.0, 40.0).mapIndexed { index, point ->
                point.copy(timestampMillis = point.timestampMillis + 10_000, isSegmentStart = index == 0)
            }

            // Act
            val smoothed = CryptoLineCurve.smoothRuns(before + after)

            // Assert
            assertThat(smoothed).isEqualTo(CryptoLineCurve.smooth(before) + CryptoLineCurve.smooth(after))
            assertThat(smoothed).isNotEqualTo(CryptoLineCurve.smooth(before + after))
        }

        @Test
        fun `GIVEN a line with no gap WHEN smoothing its runs THEN it is smoothed as a whole`() {
            // Arrange
            val points = points(4.0, 9.0, 1.0, 7.0, 3.0, 8.0, 2.0, 6.0)

            // Act
            val smoothed = CryptoLineCurve.smoothRuns(points)

            // Assert
            assertThat(smoothed).isEqualTo(CryptoLineCurve.smooth(points))
        }
    }

    private fun points(vararg prices: Double): List<Point> =
        prices.mapIndexed { index, price -> Point(START + index * STEP_MILLIS, price) }

    private fun sample(points: List<Point>): List<Double> {
        val span = points.last().timestampMillis - points.first().timestampMillis
        return (0..200).mapNotNull { CryptoLineCurve.valueAt(points.first().timestampMillis + span * it / 200, points) }
    }

    private fun maximumBend(points: List<Point>, from: Long, to: Long): Double {
        val stepMillis = 50L
        val values = (0..((to - from) / stepMillis.toDouble()).roundToInt())
            .mapNotNull { CryptoLineCurve.valueAt(from + it * stepMillis, points) }
        val stepSeconds = stepMillis / 1_000.0
        return (1 until values.lastIndex).maxOfOrNull { index ->
            abs(values[index - 1] - 2 * values[index] + values[index + 1]) / (stepSeconds * stepSeconds)
        } ?: 0.0
    }

    private companion object {
        const val START = 1_800_000_000_000L
        const val STEP_MILLIS = 1_000L
        const val TOLERANCE = 1e-9
    }
}