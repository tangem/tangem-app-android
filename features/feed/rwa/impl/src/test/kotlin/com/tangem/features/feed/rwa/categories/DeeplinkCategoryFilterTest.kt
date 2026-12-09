package com.tangem.features.feed.rwa.categories

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.markets.CoinCategory
import org.junit.jupiter.api.Test

internal class DeeplinkCategoryFilterTest {

    private val stocks = CoinCategory(
        id = "1",
        code = "stocks",
        displayName = "Stocks",
        displayOrder = 1,
        tokensCount = 1,
        isRestricted = false,
        sectors = emptyList(),
        isVisible = true,
    )

    private val filter = DeeplinkCategoryFilter()

    @Test
    fun `GIVEN nothing parked WHEN taken THEN there is nothing to apply`() {
        // Act
        val selection = filter.take(categories = listOf(stocks))

        // Assert
        assertThat(selection).isNull()
    }

    @Test
    fun `GIVEN a reset parked without a category WHEN taken THEN All is applied`() {
        // Arrange
        filter.park(categoryId = null, shouldReset = true)

        // Act
        val selection = filter.take(categories = listOf(stocks))

        // Assert
        assertThat(selection).isEqualTo(CategorySelection())
    }

    @Test
    fun `GIVEN a reset parked with a category WHEN taken THEN that category is applied`() {
        // Arrange
        filter.park(categoryId = "stocks", shouldReset = true)

        // Act
        val selection = filter.take(categories = listOf(stocks))

        // Assert
        val expected = CategorySelection(
            category = CategorySelection.Entry(id = "1", displayName = "Stocks", code = "stocks"),
        )
        assertThat(selection).isEqualTo(expected)
    }

    @Test
    fun `GIVEN a reset parked with an unknown category WHEN taken THEN All is applied`() {
        // Arrange
        filter.park(categoryId = "made-up", shouldReset = true)

        // Act
        val selection = filter.take(categories = listOf(stocks))

        // Assert
        assertThat(selection).isEqualTo(CategorySelection())
    }

    @Test
    fun `GIVEN a reset taken once WHEN taken again THEN there is nothing to apply`() {
        // Arrange
        filter.park(categoryId = null, shouldReset = true)
        filter.take(categories = listOf(stocks))

        // Act
        val selection = filter.take(categories = listOf(stocks))

        // Assert
        assertThat(selection).isNull()
    }
}