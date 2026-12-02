package com.tangem.features.polymarket.impl.placeprediction.entity

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns.DASH_SIGN
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MarketHeaderUMTest {

    private val defaultLocale = Locale.getDefault()

    @BeforeEach
    fun pinLocale() {
        Locale.setDefault(Locale.US)
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun priceLabel(model: PriceLabelModel) {
        // Arrange
        val header = MarketHeaderUM(
            title = "Will it rain?",
            imageUrl = null,
            outcomeTitle = "Yes",
            outcomePrice = model.outcomePrice,
            resolutionDateMillis = null,
            isPriceUnavailable = model.isPriceUnavailable,
            entryPrice = model.entryPrice,
        )

        // Act
        val label = header.priceLabel()

        // Assert
        assertThat(label).isEqualTo(model.expected)
    }

    internal data class PriceLabelModel(
        val outcomePrice: String?,
        val isPriceUnavailable: Boolean,
        val entryPrice: String?,
        val expected: String?,
    )

    private fun provideTestModels() = listOf(
        PriceLabelModel(outcomePrice = null, isPriceUnavailable = true, entryPrice = null, expected = DASH_SIGN),
        PriceLabelModel(outcomePrice = "86¢", isPriceUnavailable = true, entryPrice = null, expected = DASH_SIGN),
        PriceLabelModel(outcomePrice = "86¢", isPriceUnavailable = false, entryPrice = "85¢", expected = "85¢ → 86¢"),
        PriceLabelModel(outcomePrice = "86¢", isPriceUnavailable = false, entryPrice = null, expected = "86¢"),
        PriceLabelModel(
            outcomePrice = null,
            isPriceUnavailable = true,
            entryPrice = "85¢",
            expected = "85¢ → $DASH_SIGN",
        ),
        PriceLabelModel(outcomePrice = null, isPriceUnavailable = false, entryPrice = "85¢", expected = null),
        PriceLabelModel(outcomePrice = null, isPriceUnavailable = false, entryPrice = null, expected = null),
    )

    @ParameterizedTest
    @MethodSource("provideExecutionPriceModels")
    fun withExecutionPriceOf(model: ExecutionPriceModel) {
        // Arrange
        val header = MarketHeaderUM(
            title = "Will it rain?",
            imageUrl = null,
            outcomeTitle = "Yes",
            outcomePrice = QUOTE_PRICE,
            resolutionDateMillis = null,
            isPriceUnavailable = model.isPriceUnavailable,
            entryPrice = ENTRY_PRICE,
        )

        // Act
        val actual = header.withExecutionPriceOf(result = model.result)

        // Assert
        assertThat(actual).isEqualTo(
            header.copy(outcomePrice = model.expectedPrice, isPriceUnavailable = model.expectedPriceUnavailable),
        )
    }

    internal data class ExecutionPriceModel(
        val name: String,
        val result: PlaceResultUM,
        val isPriceUnavailable: Boolean = false,
        val expectedPrice: String,
        val expectedPriceUnavailable: Boolean = false,
    ) {
        override fun toString(): String = name
    }

    private fun provideExecutionPriceModels() = listOf(
        ExecutionPriceModel(
            name = "a sold position shows the price it was sold at",
            result = filled(executionPrice = EXECUTION_PRICE),
            expectedPrice = "61.3¢",
        ),
        ExecutionPriceModel(
            name = "a partly sold position shows the price it was sold at",
            result = partiallyFilled(executionPrice = EXECUTION_PRICE),
            expectedPrice = "61.3¢",
        ),
        ExecutionPriceModel(
            name = "a sold price replaces an unavailable quote price",
            result = filled(executionPrice = EXECUTION_PRICE),
            isPriceUnavailable = true,
            expectedPrice = "61.3¢",
        ),
        ExecutionPriceModel(
            name = "a price just below a tenth of a cent boundary rounds once, down",
            result = filled(executionPrice = BigDecimal("0.6124999979583333")),
            expectedPrice = "61.2¢",
        ),
        ExecutionPriceModel(
            name = "a fill without an execution price keeps the quote price",
            result = filled(executionPrice = null),
            expectedPrice = QUOTE_PRICE,
        ),
        ExecutionPriceModel(
            name = "a partial fill without an execution price keeps the quote price",
            result = partiallyFilled(executionPrice = null),
            isPriceUnavailable = true,
            expectedPrice = QUOTE_PRICE,
            expectedPriceUnavailable = true,
        ),
        ExecutionPriceModel(
            name = "an unfilled order keeps the quote price",
            result = PlaceResultUM.NotFilled(placedAt = PLACED_AT),
            expectedPrice = QUOTE_PRICE,
        ),
        ExecutionPriceModel(
            name = "an order still processing keeps the quote price",
            result = PlaceResultUM.StillProcessing(placedAt = PLACED_AT),
            expectedPrice = QUOTE_PRICE,
        ),
    )

    private companion object {
        const val QUOTE_PRICE = "73.5¢"
        const val ENTRY_PRICE = "60¢"
        const val PLACED_AT = 1_787_300_000_000L
        val EXECUTION_PRICE: BigDecimal = BigDecimal("0.612500")

        fun filled(executionPrice: BigDecimal?) = PlaceResultUM.Filled(
            placedAt = PLACED_AT,
            collateralAmount = BigDecimal("30"),
            shares = BigDecimal("48.979592"),
            executionPrice = executionPrice,
        )

        fun partiallyFilled(executionPrice: BigDecimal?) = PlaceResultUM.PartiallyFilled(
            placedAt = PLACED_AT,
            filledCollateral = BigDecimal("30"),
            requestedCollateral = BigDecimal("36"),
            shares = BigDecimal("48.979592"),
            executionPrice = executionPrice,
        )
    }
}