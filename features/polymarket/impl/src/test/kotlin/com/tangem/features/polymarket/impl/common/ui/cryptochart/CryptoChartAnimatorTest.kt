package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.google.common.truth.Truth.assertThat
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.TimeRange
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class CryptoChartAnimatorTest {
    @Test
    fun `GIVEN a new quote under the held head WHEN animating THEN the head stays and its price eases`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val old = listOf(Point(0, 100.0), Point(1000, 200.0))
        val updated = old + Point(2000, 300.0)
        val range = TimeRange(0, 2000)
        animator.frame(old, range, null, 0, 1f)
        animator.frame(updated, range, null, 10, 1f)

        // Act
        val midway = animator.frame(updated, range, null, 135, 1f)
        val finished = animator.frame(updated, range, null, 260, 1f)

        // Assert
        assertThat(midway.points.last()).isEqualTo(Point(2000, 250.0))
        assertThat(finished.points).isEqualTo(updated)
        assertThat(midway.pointAt(1f)).isEqualTo(midway.points.last())
        assertThat(midway.scale.y(midway.points.last().price)).isAtLeast(0f)
    }

    @Test
    fun `GIVEN a late quote under the held head WHEN the window moves on THEN the head does not jump ahead`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val old = listOf(Point(0, 100.0), Point(1000, 200.0))
        val updated = old + Point(2000, 300.0)
        animator.frame(old, TimeRange(0, 2000), null, 0, 1f)
        animator.frame(updated, TimeRange(0, 2000), null, 10, 1f)

        // Act
        val next = animator.frame(updated, TimeRange(16, 2016), null, 26, 1f)

        // Assert
        val head = next.points.last()
        val quote = next.points.first { it.timestampMillis == 2000L }
        assertThat(head.timestampMillis).isGreaterThan(2000L)
        assertThat(head.price).isWithin(0.5).of(quote.price)
        assertThat(head.price).isLessThan(210.0)
    }

    @Test
    fun `GIVEN a change shown at once with animations off WHEN they come back on THEN it is not replayed`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 1000)
        animator.frame(listOf(Point(0, 100.0), Point(1000, 100.0)), range, null, 0, 1f)
        val corrected = listOf(Point(0, 100.0), Point(1000, 200.0))
        animator.frame(corrected, range, null, 10, 0f)

        // Act
        val frame = animator.frame(corrected, range, null, 20, 1f)

        // Assert
        assertThat(frame.points).isEqualTo(corrected)
    }

    @Test
    fun `GIVEN a blank stretch WHEN prices come back THEN the scale does not remember the old range`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        animator.frame(listOf(Point(0, 100.0), Point(1000, 110.0)), TimeRange(0, 2000), null, 0, 1f)
        animator.frame(listOf(Point(0, 100.0), Point(1000, 110.0)), TimeRange(7000, 9000), null, 7000, 1f)
        val fresh = listOf(Point(10_000, 100.0), Point(11_000, 105.0))
        val range = TimeRange(10_000, 12_000)

        // Act
        val frame = animator.frame(fresh, range, null, 10_000, 1f)

        // Assert
        assertThat(frame.scale).isEqualTo(CryptoChartFrame.from(fresh, range, null, shape = CryptoLineShape.Raw).scale)
    }

    @Test
    fun `GIVEN a head that fell behind WHEN a new quote arrives THEN the head travels to the new time`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val old = listOf(Point(0, 100.0), Point(1000, 200.0))
        val updated = old + Point(9000, 300.0)
        val range = TimeRange(0, 10_000)
        val stale = animator.frame(old, range, null, 0, 1f)
        animator.frame(updated, range, null, 10, 1f)

        // Act
        val midway = animator.frame(updated, range, null, 135, 1f)
        val finished = animator.frame(updated, range, null, 260, 1f)

        // Assert
        assertThat(stale.points.last()).isEqualTo(Point(6000, 200.0))
        assertThat(midway.points.last().timestampMillis).isEqualTo(8000L)
        assertThat(finished.points.last()).isEqualTo(Point(10_000, 300.0))
    }

    @Test
    fun `GIVEN a gap before a new quote WHEN animating THEN the gap is never bridged`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val old = listOf(Point(0, 100.0), Point(1000, 200.0))
        val updated = old + Point(2000, 300.0, isSegmentStart = true)
        val range = TimeRange(0, 2000)
        animator.frame(old, range, null, 0, 1f)

        // Act
        val frame = animator.frame(updated, range, null, 10, 1f)

        // Assert
        assertThat(frame.points).isEqualTo(updated)
        assertThat(frame.pointAt(0.75f)).isNull()
    }

    @Test
    fun `GIVEN interrupted motion WHEN another snapshot arrives THEN it starts at the displayed head`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val old = listOf(Point(0, 100.0), Point(1000, 200.0))
        val updated = old + Point(2000, 300.0)
        val range = TimeRange(0, 3000)
        animator.frame(old, range, null, 0, 1f)
        animator.frame(updated, range, null, 10, 1f)
        val midway = animator.frame(updated, range, null, 135, 1f)

        // Act
        val next = animator.frame(updated + Point(3000, 400.0), range, null, 135, 1f)

        // Assert
        assertThat(next.points.last()).isEqualTo(midway.points.last())
    }

    @Test
    fun `GIVEN a quote every frame WHEN animating THEN the head's price keeps moving and eventually settles`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 3000)
        var points = listOf(Point(0, 100.0), Point(1000, 110.0))
        var frame = animator.frame(points, range, null, 0, 1f)

        // Act
        val displayedPrices = (1..60).map { index ->
            val elapsed = index * 16L
            points = points + Point(1000 + elapsed, 110.0 + index)
            frame = animator.frame(points, range, null, elapsed, 1f)
            frame.points.last().price
        }
        val settled = animator.frame(points, range, null, 1500, 1f)

        // Assert
        assertThat(displayedPrices).isInStrictOrder()
        assertThat(frame.points.last().timestampMillis).isEqualTo(3000L)
        assertThat(frame.points.last().price).isLessThan(points.last().price)
        assertThat(settled.points).isEqualTo(points + Point(3000, points.last().price))
    }

    @Test
    fun `GIVEN a correction every frame WHEN animating THEN the displayed price keeps progressing`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 1000)
        var points = listOf(Point(0, 100.0), Point(1000, 110.0))
        var frame = animator.frame(points, range, null, 0, 1f)

        // Act
        val displayedPrices = (1..60).map { index ->
            points = listOf(points.first(), Point(1000, 110.0 + index))
            frame = animator.frame(points, range, null, index * 16L, 1f)
            frame.points.last().price
        }
        val settled = animator.frame(points, range, null, 1500, 1f)

        // Assert
        assertThat(displayedPrices).isInStrictOrder()
        assertThat(frame.points.last().timestampMillis).isEqualTo(1000L)
        assertThat(frame.points.last().price).isLessThan(points.last().price)
        assertThat(settled.points).isEqualTo(points)
    }

    @Test
    fun `GIVEN animations disabled WHEN quotes change THEN the latest frame is applied immediately`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val old = listOf(Point(0, 100.0), Point(1000, 200.0))
        val updated = old + Point(2000, 300.0)
        val range = TimeRange(0, 2000)
        animator.frame(old, range, null, 0, 1f)

        // Act
        val frame = animator.frame(updated, range, null, 10, 0f)

        // Assert
        assertThat(frame).isEqualTo(CryptoChartFrame.from(updated, range, null, shape = CryptoLineShape.Raw))
    }

    @Test
    fun `GIVEN empty initial data WHEN first history arrives THEN it does not animate from zero price`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 2000)
        animator.frame(emptyList(), range, null, 0, 1f)
        val points = listOf(Point(0, 75000.0), Point(1000, 75001.0))

        // Act
        val frame = animator.frame(points, range, null, 10, 1f)

        // Assert
        assertThat(frame).isEqualTo(CryptoChartFrame.from(points, range, null, shape = CryptoLineShape.Raw))
    }

    @Test
    fun `GIVEN a moving window WHEN the last quote is older than the head reaches THEN nothing is shown`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(1000, 200.0))
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        animator.frame(points, TimeRange(0, 2000), null, 0, 1f)

        // Act
        val frame = animator.frame(points, TimeRange(6500, 8500), null, 6500, 1f)

        // Assert
        assertThat(frame.points).isEmpty()
    }

    @Test
    fun `GIVEN one quote held to the edge WHEN the next quote arrives THEN the line eases up from the held price`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 2000)
        val old = listOf(Point(0, 100.0))
        animator.frame(old, range, null, 0, 1f)

        // Act
        val frame = animator.frame(old + Point(1000, 200.0), range, null, 10, 1f)

        // Assert
        assertThat(frame.points).containsExactly(Point(0, 100.0), Point(1000, 100.0), Point(2000, 100.0)).inOrder()
    }

    @Test
    fun `GIVEN replaced history WHEN updating THEN the line eases from what was shown to the new history`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 3000)
        animator.frame(listOf(Point(0, 100.0), Point(1000, 200.0)), range, null, 0, 1f)
        val replacement = listOf(Point(2000, 300.0), Point(3000, 400.0))

        // Act
        val first = animator.frame(replacement, range, null, 10, 1f)
        val finished = animator.frame(replacement, range, null, 260, 1f)

        // Assert
        assertThat(first.points).containsExactly(Point(2000, 200.0), Point(3000, 200.0)).inOrder()
        assertThat(finished.points).isEqualTo(replacement)
    }

    @Test
    fun `GIVEN a calm price WHEN quotes keep coming THEN the scale stands still`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 60_000)
        var points = listOf(Point(0, 75_000.0), Point(1_000, 75_010.0))
        val initial = animator.frame(points, range, null, 0, 1f).scale

        // Act
        val scales = (2..30).map { second ->
            points = points + Point(second * 1_000L, 75_005.0 + second % 3)
            animator.frame(points, range, null, second * 1_000L, 1f).scale
        }

        // Assert
        assertThat(scales.distinct()).containsExactly(initial)
    }

    @Test
    fun `GIVEN a least span WHEN a nearly flat price is animated THEN the scale keeps that span`() {
        // Arrange
        val animator = CryptoChartAnimator(CryptoLineShape.Raw)
        val range = TimeRange(0, 60_000)
        val points = listOf(Point(0, 75_000.0), Point(1_000, 75_000.5))

        // Act
        val scale = animator.frame(points, range, null, 0, 1f, minimumPriceSpan = 22.5).scale

        // Assert
        assertThat(scale.max - scale.min).isAtLeast(22.5)
        assertThat(scale).isEqualTo(
            CryptoChartFrame.from(points, range, null, minimumPriceSpan = 22.5, shape = CryptoLineShape.Raw).scale,
        )
    }

    @Test
    fun `GIVEN a smooth line stopped at its end WHEN a later quote arrives THEN the head keeps its price`() {
        // Arrange
        val animator = CryptoChartAnimator()
        val range = TimeRange(0, 10_000)
        val quotes = List(11) { Point(it * 1_000L, 100.0) }
        animator.frame(quotes, range, null, 0, 0f)

        // Act
        val frame = animator.frame(quotes + Point(12_000, 110.0), range, null, 16, 0f)

        // Assert
        assertThat(frame.points.last()).isEqualTo(Point(10_000, 100.0))
        assertThat(frame.points.maxOf { it.price }).isEqualTo(100.0)
    }

    @Test
    fun `GIVEN a smooth line WHEN only the target changes THEN the prices are not eased again`() {
        // Arrange
        val animator = CryptoChartAnimator()
        val range = TimeRange(0, 4_000)
        val old = listOf(Point(0, 100.0), Point(1_000, 100.0), Point(2_000, 100.0), Point(4_000, 100.0))
        val corrected = listOf(Point(0, 100.0), Point(1_000, 100.0), Point(2_000, 100.0), Point(4_000, 110.0))
        animator.frame(old, range, 100.0, 0, 1f)
        animator.frame(corrected, range, 100.0, 10, 1f)

        // Act
        val frame = animator.frame(corrected, range, 105.0, 260, 1f)

        // Assert
        assertThat(frame.points.last()).isEqualTo(Point(4_000, 110.0))
    }

    @ParameterizedTest
    @ValueSource(longs = [6500, 10000, 1000000])
    fun `GIVEN ended event WHEN clock advances THEN render time remains fixed`(now: Long) {
        assertThat(cryptoRenderTime(now, 1500, 5000)).isEqualTo(5000L)
    }

    @Test
    fun `GIVEN live event WHEN applying render delay THEN time and interpolation share the delayed window`() {
        assertThat(cryptoRenderTime(5000, 1500, null)).isEqualTo(3500L)
    }
}