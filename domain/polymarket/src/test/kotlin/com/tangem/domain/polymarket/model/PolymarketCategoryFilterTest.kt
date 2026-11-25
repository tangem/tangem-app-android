package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketCategoryFilterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun fromValue(model: FromValueModel) {
        // Act
        val actual = PolymarketCategoryFilter.fromValue(model.value)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
        assertThat(actual.value).isEqualTo(model.value)
    }

    private fun provideTestModels() = listOf(
        FromValueModel(value = "games", expected = PolymarketCategoryFilter.Games),
        FromValueModel(value = "props", expected = PolymarketCategoryFilter.Props),
        FromValueModel(value = "5m", expected = CryptoPeriod.FiveMinutes),
        FromValueModel(value = "15m", expected = CryptoPeriod.FifteenMinutes),
        FromValueModel(value = "1h", expected = CryptoPeriod.OneHour),
        FromValueModel(value = "4h", expected = CryptoPeriod.FourHours),
        FromValueModel(value = "daily", expected = CryptoPeriod.Daily),
        FromValueModel(value = "today", expected = CryptoPeriod.Today),
        FromValueModel(value = "future", expected = CryptoPeriod.Future),
        FromValueModel(value = "1H", expected = PolymarketCategoryFilter.Unknown("1H")),
        FromValueModel(value = "weekly", expected = PolymarketCategoryFilter.Unknown("weekly")),
    )

    data class FromValueModel(val value: String, val expected: PolymarketCategoryFilter)
}