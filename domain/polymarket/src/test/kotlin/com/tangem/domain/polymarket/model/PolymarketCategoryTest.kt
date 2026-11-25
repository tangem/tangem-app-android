package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod.FifteenMinutes
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod.FiveMinutes
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod.Future
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod.Today
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.Games
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.Props
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.Unknown
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketCategoryTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN server filters WHEN selectableFilters THEN known filters kept only when at least two`(
        model: SelectableFiltersModel,
    ) {
        // Arrange
        val category = PolymarketCategory(id = 1, label = "Sports", icon = null, filters = model.filters)

        // Act
        val actual = category.selectableFilters(areCryptoPeriodsOffered = model.areCryptoPeriodsOffered)

        // Assert
        assertThat(actual).containsExactlyElementsIn(model.expected).inOrder()
    }

    private fun provideTestModels() = listOf(
        SelectableFiltersModel(filters = emptyList(), expected = emptyList()),
        SelectableFiltersModel(filters = listOf(Games), expected = emptyList()),
        SelectableFiltersModel(filters = listOf(Games, Unknown("later")), expected = emptyList()),
        SelectableFiltersModel(filters = listOf(Props, Games), expected = listOf(Props, Games)),
        SelectableFiltersModel(filters = listOf(Games, Unknown("later"), Props), expected = listOf(Games, Props)),
        SelectableFiltersModel(
            filters = listOf(FifteenMinutes, FiveMinutes, Unknown("later")),
            areCryptoPeriodsOffered = true,
            expected = listOf(FifteenMinutes, FiveMinutes),
        ),
        SelectableFiltersModel(filters = listOf(FifteenMinutes, FiveMinutes), expected = emptyList()),
        SelectableFiltersModel(
            filters = listOf(Games, Today, Props, Future),
            areCryptoPeriodsOffered = true,
            expected = listOf(Games, Today, Props, Future),
        ),
        SelectableFiltersModel(filters = listOf(Games, Today, Props, Future), expected = listOf(Games, Props)),
        SelectableFiltersModel(filters = listOf(Games, Today, Future), expected = emptyList()),
        SelectableFiltersModel(filters = listOf(Today), areCryptoPeriodsOffered = true, expected = emptyList()),
    )

    data class SelectableFiltersModel(
        val filters: List<PolymarketCategoryFilter>,
        val expected: List<PolymarketCategoryFilter>,
        val areCryptoPeriodsOffered: Boolean = false,
    )
}