package com.tangem.features.polymarket.impl.common.positions

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class PolymarketBetRowLayoutTest {

    private val gaps = BetRowGaps(bubbleMetrics = 4, action = 12, tier = 8)

    @Test
    fun `GIVEN bubble, metrics and action fit in one row WHEN resolved THEN all three stay on one row`() {
        // Arrange
        val sizes = BetRowSizes(
            bubble = IntSize(width = 50, height = 32),
            metrics = IntSize(width = 100, height = 36),
            action = IntSize(width = 120, height = 28),
        )

        // Act
        val placement = resolveBetRowPlacement(maxWidth = 300, sizes = sizes, gaps = gaps)

        // Assert
        assertThat(placement).isEqualTo(
            BetRowPlacement(
                width = 300,
                height = 36,
                bubble = IntOffset(x = 0, y = 4),
                metrics = IntOffset(x = 54, y = 0),
                action = IntOffset(x = 180, y = 4),
            ),
        )
    }

    @Test
    fun `GIVEN long outcome bubble WHEN single row overflows THEN bubble stacks above metrics and action`() {
        // Arrange
        val sizes = BetRowSizes(
            bubble = IntSize(width = 240, height = 32),
            metrics = IntSize(width = 110, height = 36),
            action = IntSize(width = 120, height = 28),
        )

        // Act
        val placement = resolveBetRowPlacement(maxWidth = 296, sizes = sizes, gaps = gaps)

        // Assert
        assertThat(placement).isEqualTo(
            BetRowPlacement(
                width = 296,
                height = 76,
                bubble = IntOffset(x = 0, y = 0),
                metrics = IntOffset(x = 0, y = 40),
                action = IntOffset(x = 176, y = 44),
            ),
        )
    }

    @Test
    fun `GIVEN narrow width where metrics and action overflow WHEN resolved THEN all three stack vertically`() {
        // Arrange
        val sizes = BetRowSizes(
            bubble = IntSize(width = 200, height = 32),
            metrics = IntSize(width = 160, height = 40),
            action = IntSize(width = 150, height = 32),
        )

        // Act
        val placement = resolveBetRowPlacement(maxWidth = 260, sizes = sizes, gaps = gaps)

        // Assert
        assertThat(placement).isEqualTo(
            BetRowPlacement(
                width = 260,
                height = 120,
                bubble = IntOffset(x = 0, y = 0),
                metrics = IntOffset(x = 0, y = 40),
                action = IntOffset(x = 110, y = 88),
            ),
        )
    }

    @Test
    fun `GIVEN unbounded width WHEN resolved THEN single row hugs content width`() {
        // Arrange
        val sizes = BetRowSizes(
            bubble = IntSize(width = 50, height = 32),
            metrics = IntSize(width = 100, height = 36),
            action = IntSize(width = 120, height = 28),
        )

        // Act
        val placement = resolveBetRowPlacement(maxWidth = Int.MAX_VALUE, sizes = sizes, gaps = gaps)

        // Assert
        assertThat(placement).isEqualTo(
            BetRowPlacement(
                width = 286,
                height = 36,
                bubble = IntOffset(x = 0, y = 4),
                metrics = IntOffset(x = 54, y = 0),
                action = IntOffset(x = 166, y = 4),
            ),
        )
    }

    @Test
    fun `GIVEN action taller than bubble and metrics in one row WHEN resolved THEN left group centers vertically`() {
        // Arrange
        val sizes = BetRowSizes(
            bubble = IntSize(width = 50, height = 24),
            metrics = IntSize(width = 100, height = 28),
            action = IntSize(width = 120, height = 40),
        )

        // Act
        val placement = resolveBetRowPlacement(maxWidth = 300, sizes = sizes, gaps = gaps)

        // Assert
        assertThat(placement).isEqualTo(
            BetRowPlacement(
                width = 300,
                height = 40,
                bubble = IntOffset(x = 0, y = 10),
                metrics = IntOffset(x = 54, y = 6),
                action = IntOffset(x = 180, y = 0),
            ),
        )
    }
}