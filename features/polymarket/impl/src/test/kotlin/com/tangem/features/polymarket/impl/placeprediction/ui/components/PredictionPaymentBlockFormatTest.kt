package com.tangem.features.polymarket.impl.placeprediction.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionPaymentBlockFormatTest {

    private val defaultLocale = Locale.getDefault()

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    @ParameterizedTest
    @MethodSource("provideSellSharesModels")
    fun `GIVEN a share amount string and locale WHEN formatted for closing summary THEN keeps decimal separator`(
        model: SellSharesModel,
    ) {
        // Arrange
        Locale.setDefault(model.locale)

        // Act
        val actual = formatSummarySellShares(model.amountValue)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideBuyAmountModels")
    fun `GIVEN a buy amount string and locale WHEN formatted for summary THEN parses invariant and locale separators`(
        model: BuyAmountModel,
    ) {
        // Arrange
        Locale.setDefault(model.locale)

        // Act
        val actual = formatSummaryBuyAmount(model.amountValue)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideSellSharesModels() = listOf(
        SellSharesModel(locale = RU_LOCALE, amountValue = "5.4842", expected = "5,48"),
        SellSharesModel(locale = RU_LOCALE, amountValue = "5,4842", expected = "5,48"),
        SellSharesModel(locale = RU_LOCALE, amountValue = "0.0063", expected = "0,0063"),
        SellSharesModel(locale = Locale.US, amountValue = "5.4842", expected = "5.48"),
        SellSharesModel(locale = Locale.GERMANY, amountValue = "5.4842", expected = "5,48"),
        SellSharesModel(locale = RU_LOCALE, amountValue = "", expected = "0"),
    )

    private fun provideBuyAmountModels() = listOf(
        BuyAmountModel(locale = RU_LOCALE, amountValue = "2.5", expected = "2,50\u00A0$"),
        BuyAmountModel(locale = RU_LOCALE, amountValue = "2,5", expected = "2,50\u00A0$"),
        BuyAmountModel(locale = Locale.US, amountValue = "2.5", expected = "$2.50"),
        BuyAmountModel(locale = Locale.US, amountValue = "2,5", expected = "$2.50"),
        BuyAmountModel(locale = Locale.US, amountValue = "10", expected = "$10"),
        BuyAmountModel(locale = Locale.US, amountValue = "", expected = "$0"),
    )

    data class SellSharesModel(
        val locale: Locale,
        val amountValue: String,
        val expected: String,
    )

    data class BuyAmountModel(
        val locale: Locale,
        val amountValue: String,
        val expected: String,
    )

    private companion object {
        val RU_LOCALE: Locale = Locale.forLanguageTag("ru-RU")
    }
}