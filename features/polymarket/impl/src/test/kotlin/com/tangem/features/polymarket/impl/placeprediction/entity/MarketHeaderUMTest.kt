package com.tangem.features.polymarket.impl.placeprediction.entity

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns.DASH_SIGN
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale
import java.util.TimeZone

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MarketHeaderUMTest {

    private val defaultLocale = Locale.getDefault()
    private val defaultTimeZone = TimeZone.getDefault()

    @BeforeEach
    fun pinLocaleAndTimeZone() {
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
    }

    @AfterEach
    fun restoreLocaleAndTimeZone() {
        Locale.setDefault(defaultLocale)
        TimeZone.setDefault(defaultTimeZone)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun priceLabel(model: PriceLabelModel) {
        // Arrange
        val header = MarketHeaderUM(
            title = "Will it rain?",
            imageUrl = null,
            outcomeTitle = stringReference("Yes"),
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
    @ValueSource(strings = ["2026-09-10T00:00:00Z", "2026-09-10T23:59:59Z"])
    fun `GIVEN market ending on a UTC day WHEN resolutionDay THEN shows that calendar day like the position`(
        endDateIso: String,
    ) {
        // Arrange
        val endDate = Instant.parse(endDateIso)
        val header = header(outcomePrice = QUOTE_PRICE, isPriceUnavailable = false)
            .copy(resolutionDateMillis = endDate.toEpochMilli())

        // Act
        val actual = header.resolutionDay()

        // Assert
        assertThat(actual).isEqualTo("Sep 10, 2026")
    }

    @Test
    fun `GIVEN no resolution date WHEN resolutionDay THEN returns null`() {
        // Arrange
        val header = header(outcomePrice = QUOTE_PRICE, isPriceUnavailable = false)

        // Act
        val actual = header.resolutionDay()

        // Assert
        assertThat(actual).isNull()
    }

    @ParameterizedTest
    @MethodSource("provideExecutionPriceModels")
    fun withExecutionPriceOf(model: ExecutionPriceModel) {
        // Arrange
        val header = header(outcomePrice = QUOTE_PRICE, isPriceUnavailable = model.isPriceUnavailable)

        // Act
        val actual = header.withExecutionPriceOf(result = model.result, side = model.side)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class ExecutionPriceModel(
        val name: String,
        val side: PredictionOrderSide,
        val result: PlaceResultUM,
        val expected: MarketHeaderUM,
        val isPriceUnavailable: Boolean = false,
    ) {
        override fun toString(): String = name
    }

    private fun provideExecutionPriceModels() = listOf(
        ExecutionPriceModel(
            name = "a sold position shows the price it was sold at",
            side = PredictionOrderSide.SELL,
            result = filled(executionPrice = EXECUTION_PRICE),
            expected = header(outcomePrice = "61.3¢", isPriceUnavailable = false),
        ),
        ExecutionPriceModel(
            name = "a partly sold position shows the price it was sold at",
            side = PredictionOrderSide.SELL,
            result = partiallyFilled(executionPrice = EXECUTION_PRICE),
            expected = header(outcomePrice = "61.3¢", isPriceUnavailable = false),
        ),
        ExecutionPriceModel(
            name = "a sold price replaces an unavailable quote price",
            side = PredictionOrderSide.SELL,
            result = filled(executionPrice = EXECUTION_PRICE),
            isPriceUnavailable = true,
            expected = header(outcomePrice = "61.3¢", isPriceUnavailable = false),
        ),
        ExecutionPriceModel(
            name = "a price just below a tenth of a cent boundary rounds once, down",
            side = PredictionOrderSide.SELL,
            result = filled(executionPrice = BigDecimal("0.6124999979583333")),
            expected = header(outcomePrice = "61.2¢", isPriceUnavailable = false),
        ),
        ExecutionPriceModel(
            name = "a sale without an execution price shows the price as unavailable",
            side = PredictionOrderSide.SELL,
            result = filled(executionPrice = null),
            expected = header(outcomePrice = "73.5¢", isPriceUnavailable = true, entryPrice = null),
        ),
        ExecutionPriceModel(
            name = "a partial sale without an execution price shows the price as unavailable",
            side = PredictionOrderSide.SELL,
            result = partiallyFilled(executionPrice = null),
            expected = header(outcomePrice = "73.5¢", isPriceUnavailable = true, entryPrice = null),
        ),
        ExecutionPriceModel(
            name = "an unfilled sale shows the price as unavailable",
            side = PredictionOrderSide.SELL,
            result = PlaceResultUM.NotFilled(placedAt = PLACED_AT),
            expected = header(outcomePrice = "73.5¢", isPriceUnavailable = true, entryPrice = null),
        ),
        ExecutionPriceModel(
            name = "a sale still processing shows the price as unavailable",
            side = PredictionOrderSide.SELL,
            result = PlaceResultUM.StillProcessing(placedAt = PLACED_AT),
            expected = header(outcomePrice = "73.5¢", isPriceUnavailable = true, entryPrice = null),
        ),
        ExecutionPriceModel(
            name = "a buy keeps the quote price",
            side = PredictionOrderSide.BUY,
            result = filled(executionPrice = null),
            expected = header(outcomePrice = "73.5¢", isPriceUnavailable = false),
        ),
        ExecutionPriceModel(
            name = "an unfilled buy keeps the quote price",
            side = PredictionOrderSide.BUY,
            result = PlaceResultUM.NotFilled(placedAt = PLACED_AT),
            expected = header(outcomePrice = "73.5¢", isPriceUnavailable = false),
        ),
        ExecutionPriceModel(
            name = "a buy keeps an unavailable quote price as it is",
            side = PredictionOrderSide.BUY,
            result = PlaceResultUM.StillProcessing(placedAt = PLACED_AT),
            isPriceUnavailable = true,
            expected = header(outcomePrice = "73.5¢", isPriceUnavailable = true),
        ),
    )

    private companion object {
        const val QUOTE_PRICE = "73.5¢"
        const val PLACED_AT = 1_787_300_000_000L
        val EXECUTION_PRICE: BigDecimal = BigDecimal("0.612500")

        fun header(outcomePrice: String, isPriceUnavailable: Boolean, entryPrice: String? = "60¢") = MarketHeaderUM(
            title = "Will it rain?",
            imageUrl = null,
            outcomeTitle = stringReference("Yes"),
            outcomePrice = outcomePrice,
            resolutionDateMillis = null,
            isPriceUnavailable = isPriceUnavailable,
            entryPrice = entryPrice,
        )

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