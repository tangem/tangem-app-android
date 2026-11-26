package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.google.common.truth.Truth.assertThat
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.TimeRange
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.math.RoundingMode

internal class CryptoChartGeometryTest {
    @Test
    fun `GIVEN irregular observations WHEN clipping THEN boundaries interpolate by time`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(10, 200.0), Point(100, 110.0))

        // Act
        val visible = points.visiblePoints(TimeRange(5, 55))

        // Assert
        assertThat(visible).containsExactly(Point(5, 150.0), Point(10, 200.0), Point(55, 155.0)).inOrder()
    }

    @Test
    fun `GIVEN a known gap WHEN clipping across it THEN neither boundary is fabricated`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(20, 200.0, isSegmentStart = true), Point(30, 300.0))

        // Act
        val visible = points.visiblePoints(TimeRange(10, 25))

        // Assert
        assertThat(visible).containsExactly(Point(20, 200.0, isSegmentStart = true), Point(25, 250.0)).inOrder()
        assertThat(points.priceAt(10)).isNull()
    }

    @Test
    fun `GIVEN a quote a little before the window WHEN clipping THEN the line holds its price across the window`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(10, 200.0))

        // Act
        val visible = points.visiblePoints(TimeRange(20, 30))

        // Assert
        assertThat(visible).containsExactly(Point(20, 200.0), Point(30, 200.0)).inOrder()
        assertThat(points.priceAt(20)).isNull()
    }

    @Test
    fun `GIVEN a quote inside a long window WHEN clipping THEN the head stops five seconds after it`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(1_000, 200.0))

        // Act
        val visible = points.visiblePoints(TimeRange(0, 60_000))

        // Assert
        assertThat(visible).containsExactly(Point(0, 100.0), Point(1_000, 200.0), Point(6_000, 200.0)).inOrder()
    }

    @Test
    fun `GIVEN quotes older than the head reaches WHEN clipping THEN nothing is shown`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(1_000, 200.0))

        // Act
        val visible = points.visiblePoints(TimeRange(7_000, 60_000))

        // Assert
        assertThat(visible).isEmpty()
    }

    @Test
    fun `GIVEN a future observation WHEN displaying current window THEN it does not become the latest price`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(100, 200.0))

        // Act
        val visible = points.visiblePoints(TimeRange(0, 50))

        // Assert
        assertThat(visible).containsExactly(Point(0, 100.0), Point(50, 150.0)).inOrder()
    }

    @ParameterizedTest
    @ValueSource(longs = [0, 50, 100])
    fun `GIVEN one observation WHEN displaying its interval THEN the line runs from it to the end`(timestamp: Long) {
        // Arrange
        val point = Point(timestamp, 100.0)

        // Act
        val visible = listOf(point).visiblePoints(TimeRange(0, 100))

        // Assert
        assertThat(visible).isEqualTo(listOf(point, Point(100, 100.0)).distinct())
    }

    @ParameterizedTest
    @ValueSource(doubles = [0.0, 0.00000001, 0.5, 2500.0, 75000.0])
    fun `GIVEN a flat series WHEN scaling THEN its price is visible and all labels are distinct`(price: Double) {
        // Arrange
        val points = listOf(Point(0, price), Point(10, price))

        // Act
        val scale = CryptoChartScale.fitted(points, target = null, minimumSpan = 0.0)
        val labels = buildList {
            scale.forEachTick { value, fractionDigits, _ ->
                add(BigDecimal.valueOf(value).setScale(fractionDigits, RoundingMode.HALF_UP).toPlainString())
            }
        }

        // Assert
        assertThat(scale.y(price)).isAtLeast(0f)
        assertThat(scale.y(price)).isAtMost(1f)
        assertThat(scale.min).isAtLeast(0.0)
        assertThat(scale.max).isGreaterThan(scale.min)
        assertThat(labels.size).isIn(5..11)
        assertThat(labels).containsNoDuplicates()
    }

    @Test
    fun `GIVEN a grid changing its step WHEN listing ticks THEN shared lines stay and the rest cross-fade`() {
        // Arrange
        val scale = CryptoChartScale(min = 100.0, max = 120.0, step = 10.0, fadingStep = 5.0, stepProgress = 0.25f)

        // Act
        val ticks = buildList { scale.forEachTick { value, _, alpha -> add(value to alpha) } }

        // Assert
        assertThat(ticks).containsExactly(
            100.0 to 1f,
            110.0 to 1f,
            120.0 to 1f,
            105.0 to 0.75f,
            115.0 to 0.75f,
        ).inOrder()
    }

    @ParameterizedTest
    @ValueSource(doubles = [1e16, 1e-11, 4.9e-324])
    fun `GIVEN a price no feed would send WHEN scaling THEN the ticks are few and the price has a place`(
        price: Double,
    ) {
        // Arrange
        val points = listOf(Point(0, price), Point(10, price))

        // Act
        val scale = CryptoChartScale.fitted(points, target = null, minimumSpan = 0.0)
        var ticks = 0
        scale.forEachTick { _, _, _ -> ticks++ }

        // Assert
        assertThat(ticks).isAtMost(CryptoChartScale.MAXIMUM_TICK_COUNT + 1)
        assertThat(scale.y(price).isNaN()).isFalse()
    }

    @Test
    fun `GIVEN points far apart WHEN reading the frame between them THEN the price is the drawn curve's`() {
        // Arrange
        val points = listOf(Point(0, 100.0), Point(10_000, 110.0), Point(20_000, 100.0))
        val frame = CryptoChartFrame.from(points, TimeRange(0, 20_000), null, shape = CryptoLineShape.Raw)

        // Act
        val between = frame.priceAt(5_000)
        val atPoint = frame.priceAt(10_000)
        val inspected = frame.pointAt(0.25f)

        // Assert
        assertThat(between).isEqualTo(106.25)
        assertThat(atPoint).isEqualTo(110.0)
        assertThat(inspected).isEqualTo(Point(5_000, 106.25))
    }

    @Test
    fun `GIVEN a gap and the ends of the line WHEN reading the frame there THEN there is no price`() {
        // Arrange
        val points = listOf(Point(1_000, 100.0), Point(2_000, 110.0), Point(4_000, 100.0, isSegmentStart = true))
        val frame = CryptoChartFrame.from(points, TimeRange(0, 4_000), null, shape = CryptoLineShape.Raw)

        // Act
        val prices = listOf(500L, 3_000L, 4_000L).map(frame::priceAt)

        // Assert
        assertThat(prices).containsExactly(null, null, 100.0).inOrder()
    }

    @Test
    fun `GIVEN a scale of no height WHEN placing a price THEN it stands in the middle`() {
        // Arrange
        val scale = CryptoChartScale(min = 100.0, max = 100.0, step = 1.0)

        // Act
        val y = scale.y(100.0)

        // Assert
        assertThat(y).isEqualTo(0.5f)
    }

    @Test
    fun `GIVEN a least span wider than the prices WHEN scaling THEN the range covers that span`() {
        // Arrange
        val points = listOf(Point(0, 75_000.0), Point(10, 75_001.0))

        // Act
        val scale = CryptoChartScale.fitted(points, target = null, minimumSpan = 22.5)

        // Assert
        assertThat(scale.max - scale.min).isAtLeast(22.5)
    }

    @Test
    fun `GIVEN a distant target WHEN scaling actual prices THEN the price movement stays legible`() {
        // Arrange
        val points = listOf(Point(0, 75_000.0), Point(10, 75_010.0))

        // Act
        val scale = CryptoChartScale.fitted(points, target = 10_000.0, minimumSpan = 0.0)

        // Assert
        assertThat(scale).isEqualTo(CryptoChartScale.fitted(points, target = null, minimumSpan = 0.0))
        assertThat(scale.y(10_000.0)).isGreaterThan(1f)
    }

    @Test
    fun `GIVEN whole day interval WHEN projecting minute offset THEN position uses the whole day`() {
        // Arrange
        val range = TimeRange(0, 86_400_000)

        // Act
        val x = range.x(60_000)

        // Assert
        assertThat(x).isWithin(0.000001f).of(1f / 1440)
    }
}