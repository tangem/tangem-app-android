package com.tangem.features.polymarket.impl.common.ui.cryptochart

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.sin

internal class CryptoLineDecimationTest {

    @Test
    fun `GIVEN points in pixel columns of their own WHEN decimating THEN all are kept`() {
        // Arrange
        val points = listOf(Sample(0f, 1.0), Sample(5f, 3.0), Sample(10f, 2.0), Sample(15f, 4.0))

        // Act
        val decimated = decimate(points)

        // Assert
        assertThat(decimated).isEqualTo(points)
    }

    @Test
    fun `GIVEN a crowded pixel column WHEN decimating THEN its first, lowest, highest and last stay in order`() {
        // Arrange
        val points = listOf(
            Sample(0f, 5.0),
            Sample(0.1f, 9.0),
            Sample(0.2f, 6.0),
            Sample(0.3f, 1.0),
            Sample(0.4f, 7.0),
            Sample(0.5f, 4.0),
            Sample(3f, 2.0),
        )

        // Act
        val decimated = decimate(points)

        // Assert
        assertThat(decimated).containsExactly(points[0], points[1], points[3], points[5], points[6]).inOrder()
    }

    @Test
    fun `GIVEN a flat crowded column WHEN decimating THEN only its first and last points stay`() {
        // Arrange
        val points = List(10) { Sample(it * 0.05f, 1.0) }

        // Act
        val decimated = decimate(points)

        // Assert
        assertThat(decimated).containsExactly(points.first(), points.last()).inOrder()
    }

    @Test
    fun `GIVEN far more points than pixels WHEN decimating THEN a column keeps four at most and the extremes stay`() {
        // Arrange
        val points = List(10_000) { Sample(it * 0.01f, sin(it.toDouble())) }

        // Act
        val decimated = decimate(points)

        // Assert
        assertThat(decimated.size).isAtMost(4 * 101)
        assertThat(decimated.first()).isEqualTo(points.first())
        assertThat(decimated.last()).isEqualTo(points.last())
        assertThat(decimated.minOf { it.value }).isEqualTo(points.minOf { it.value })
        assertThat(decimated.maxOf { it.value }).isEqualTo(points.maxOf { it.value })
    }

    @Test
    fun `GIVEN a column of no width WHEN decimating THEN the points are left as they are`() {
        // Arrange
        val points = List(10) { Sample(it * 0.05f, it.toDouble()) }

        // Act
        val decimated = CryptoLineDecimation.decimate(points, columnWidth = 0f, x = { it.x }, value = { it.value })

        // Assert
        assertThat(decimated).isEqualTo(points)
    }

    private fun decimate(points: List<Sample>): List<Sample> =
        CryptoLineDecimation.decimate(points, columnWidth = 1f, x = { it.x }, value = { it.value })

    private data class Sample(val x: Float, val value: Double)
}