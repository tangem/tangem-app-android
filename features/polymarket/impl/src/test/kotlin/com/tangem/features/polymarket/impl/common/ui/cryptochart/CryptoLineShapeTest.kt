package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.google.common.truth.Truth.assertThat
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.TimeRange
import org.junit.jupiter.api.Test

internal class CryptoLineShapeTest {

    @Test
    fun `GIVEN jagged quotes WHEN shaping them smooth THEN the head keeps its price and the line is not the raw one`() {
        // Arrange
        val range = TimeRange(START + 10_000, START + 39_500)

        // Act
        val smooth = CryptoLineShape.Smooth.points(QUOTES, range)
        val raw = CryptoLineShape.Raw.points(QUOTES, range)

        // Assert
        assertThat(smooth.last()).isEqualTo(raw.last())
        assertThat(smooth.map { it.timestampMillis }).isEqualTo(raw.map { it.timestampMillis })
        assertThat(smooth).isNotEqualTo(raw)
    }

    @Test
    fun `GIVEN a quote from beyond the range WHEN shaping smooth THEN the line in the range does not change`() {
        // Arrange
        val range = TimeRange(START + 10_000, START + 30_000)
        val later = QUOTES + Point(START + 41_000, 500.0)

        // Act
        val before = CryptoLineShape.Smooth.points(QUOTES.take(31), range)
        val after = CryptoLineShape.Smooth.points(later, range)

        // Assert
        assertThat(after.dropLast(1)).isEqualTo(before.dropLast(1))
        assertThat(after.last()).isEqualTo(Point(START + 30_000, QUOTES[30].price))
    }

    @Test
    fun `GIVEN quotes before the range WHEN shaping smooth THEN the start of the line is fitted, not fixed`() {
        // Arrange
        val range = TimeRange(START + 10_500, START + 39_000)
        val lead = TimeRange(START + 5_500, START + 39_000)

        // Act
        val smooth = CryptoLineShape.Smooth.points(QUOTES, range)
        val fitted = CryptoLineCurve.smoothRuns(QUOTES.visiblePoints(lead))

        // Assert
        assertThat(smooth.first()).isEqualTo(fitted.priceAt(START + 10_500))
        assertThat(smooth.first()).isNotEqualTo(QUOTES.priceAt(START + 10_500))
        assertThat(smooth.drop(1)).isEqualTo(fitted.filter { it.timestampMillis > START + 10_500 })
    }

    @Test
    fun `GIVEN quotes that have gone quiet WHEN shaping smooth THEN the head is held five seconds and no longer`() {
        // Arrange
        val range = TimeRange(START + 10_000, START + 60_000)

        // Act
        val smooth = CryptoLineShape.Smooth.points(QUOTES, range)

        // Assert
        assertThat(smooth.last()).isEqualTo(Point(START + 44_000, QUOTES.last().price))
    }

    @Test
    fun `GIVEN quotes too old for the range WHEN shaping smooth THEN there is no line`() {
        // Act
        val smooth = CryptoLineShape.Smooth.points(QUOTES, TimeRange(START + 50_000, START + 60_000))

        // Assert
        assertThat(smooth).isEmpty()
    }

    @Test
    fun `GIVEN more quotes than a fit per frame can take WHEN shaping smooth THEN they are left as they are`() {
        // Arrange
        val dense = List(2_000) { Point(START + it * 16L, 100.0 + it % 7) }
        val range = TimeRange(START, START + 32_000)

        // Act
        val smooth = CryptoLineShape.Smooth.points(dense, range)

        // Assert
        assertThat(smooth).isEqualTo(dense.visiblePoints(range))
    }

    @Test
    fun `GIVEN a gap in the quotes WHEN shaping smooth THEN the line still starts a segment there`() {
        // Arrange
        val gapped = QUOTES.mapIndexed { index, point -> point.copy(isSegmentStart = index == 20) }
        val range = TimeRange(START + 10_000, START + 39_000)

        // Act
        val smooth = CryptoLineShape.Smooth.points(gapped, range)

        // Assert
        assertThat(smooth.filter { it.isSegmentStart }.map { it.timestampMillis }).containsExactly(START + 20_000)
    }

    private companion object {
        const val START = 1_800_000_000_000L
        val NOISE = doubleArrayOf(0.6, -0.9, 0.3, 1.0, -0.4, -1.0, 0.8, -0.2, 0.5, -0.7)
        val QUOTES = List(40) { Point(START + it * 1_000L, 100.0 + it / 3 + NOISE[it % NOISE.size]) }
    }
}