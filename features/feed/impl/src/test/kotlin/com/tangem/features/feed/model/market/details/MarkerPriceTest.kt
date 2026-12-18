package com.tangem.features.feed.model.market.details

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class MarkerPriceTest {

    private val placeholder = BigDecimal.ZERO

    @Test
    fun `GIVEN no price loaded WHEN marker cleared THEN the zero placeholder is not shown`() {
        // Act
        val actual = resolveMarkerPrice(selectedPrice = null, currentPrice = placeholder, isCurrentPriceKnown = false)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN no price loaded WHEN marker selected THEN the marker price is shown`() {
        // Act
        val actual = resolveMarkerPrice(
            selectedPrice = BigDecimal("12"),
            currentPrice = placeholder,
            isCurrentPriceKnown = false,
        )

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("12"))
    }

    @Test
    fun `GIVEN price loaded WHEN marker cleared THEN the current price is shown`() {
        // Act
        val actual = resolveMarkerPrice(
            selectedPrice = null,
            currentPrice = BigDecimal("2000"),
            isCurrentPriceKnown = true,
        )

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("2000"))
    }

    @Test
    fun `GIVEN no price loaded WHEN marker selected THEN no change is shown`() {
        // Act
        val actual = resolveMarkerPercent(
            selectedPrice = BigDecimal("12"),
            currentPrice = BigDecimal.ZERO,
            isCurrentPriceKnown = false,
            intervalPercent = BigDecimal("0.05"),
        )

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN no price loaded WHEN marker cleared THEN the interval change is shown`() {
        // Act
        val actual = resolveMarkerPercent(
            selectedPrice = null,
            currentPrice = BigDecimal.ZERO,
            isCurrentPriceKnown = false,
            intervalPercent = BigDecimal("0.05"),
        )

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.05"))
    }

    @Test
    fun `GIVEN price loaded WHEN marker selected THEN the change against the marker price is shown`() {
        // Act
        val actual = resolveMarkerPercent(
            selectedPrice = BigDecimal("100"),
            currentPrice = BigDecimal("110"),
            isCurrentPriceKnown = true,
            intervalPercent = BigDecimal("0.05"),
        )

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.1000"))
    }

    @Test
    fun `GIVEN price loaded WHEN marker cleared THEN the interval change is shown`() {
        // Act
        val actual = resolveMarkerPercent(
            selectedPrice = null,
            currentPrice = BigDecimal("110"),
            isCurrentPriceKnown = true,
            intervalPercent = BigDecimal("0.05"),
        )

        // Assert
        assertThat(actual).isEqualTo(BigDecimal("0.05"))
    }
}