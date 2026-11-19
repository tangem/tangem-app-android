package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketCategoryFilterUMConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun convertLabel(model: LabelModel) {
        // Act
        val actual = PolymarketCategoryFilterUMConverter.convert(listOf(model.filter), selected = null, onSelect = {})

        // Assert
        assertThat(actual.map { it.id to it.label }).containsExactly(model.filter.value to model.expected)
    }

    @Test
    fun `GIVEN filters with an unknown one WHEN convert THEN known tabs keep their order and the selected is marked`() {
        // Arrange
        val selected = mutableListOf<PolymarketCategoryFilter>()
        val filters = listOf(CryptoPeriod.Daily, PolymarketCategoryFilter.Unknown("weekly"), CryptoPeriod.FiveMinutes)

        // Act
        val actual = PolymarketCategoryFilterUMConverter.convert(filters, CryptoPeriod.FiveMinutes, selected::add)
        actual.first().onClick()

        // Assert
        assertThat(actual.map { it.id }).containsExactly("daily", "5m").inOrder()
        assertThat(actual.map { it.isSelected }).containsExactly(false, true).inOrder()
        assertThat(selected).containsExactly(CryptoPeriod.Daily)
    }

    private fun provideTestModels() = listOf(
        LabelModel(PolymarketCategoryFilter.Games, resourceReference(R.string.prediction_filter_games)),
        LabelModel(PolymarketCategoryFilter.Props, resourceReference(R.string.prediction_filter_questions)),
        LabelModel(CryptoPeriod.FiveMinutes, resourceReference(R.string.prediction_filter_5m)),
        LabelModel(CryptoPeriod.FifteenMinutes, resourceReference(R.string.prediction_filter_15m)),
        LabelModel(CryptoPeriod.OneHour, resourceReference(R.string.prediction_filter_1h)),
        LabelModel(CryptoPeriod.FourHours, resourceReference(R.string.prediction_filter_4h)),
        LabelModel(CryptoPeriod.Daily, resourceReference(R.string.prediction_filter_daily)),
        LabelModel(CryptoPeriod.Today, resourceReference(R.string.common_today)),
        LabelModel(CryptoPeriod.Future, resourceReference(R.string.prediction_filter_future)),
    )

    data class LabelModel(val filter: PolymarketCategoryFilter, val expected: TextReference)
}