package com.tangem.features.polymarket.impl.crypto.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.util.Locale

internal class PolymarketCryptoPriceFormatTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FractionDigits {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN reference price WHEN fractionDigits THEN six significant digits within 2 to 8`(model: Model) {
            // Act
            val actual = PolymarketCryptoPriceFormat.fractionDigits(model.reference?.toBigDecimal())

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            Model(reference = null, expected = 2),
            Model(reference = "0", expected = 2),
            Model(reference = "0.000", expected = 2),
            Model(reference = "1234567.8", expected = 2),
            Model(reference = "78541", expected = 2),
            Model(reference = "78541.00", expected = 2),
            Model(reference = "-78541", expected = 2),
            Model(reference = "633.4", expected = 3),
            Model(reference = "78.541", expected = 4),
            Model(reference = "1", expected = 5),
            Model(reference = "0.254718", expected = 6),
            Model(reference = "0.05", expected = 7),
            Model(reference = "0.000123456", expected = 8),
            Model(reference = "1E+3", expected = 2),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Format {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN price and digits WHEN format THEN dollars with exactly that many digits rounded half up`(
            model: FormatModel,
        ) {
            // Act
            val actual = PolymarketCryptoPriceFormat.format(
                price = BigDecimal(model.price),
                fractionDigits = model.digits,
                locale = Locale.US,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN no price WHEN format THEN dash`() {
            // Act
            val actual = PolymarketCryptoPriceFormat.format(price = null, fractionDigits = 2, locale = Locale.US)

            // Assert
            assertThat(actual).isEqualTo("—")
        }

        private fun provideTestModels() = listOf(
            FormatModel(price = "78541", digits = 2, expected = "$78,541.00"),
            FormatModel(price = "78541.005", digits = 2, expected = "$78,541.01"),
            FormatModel(price = "633.4", digits = 3, expected = "$633.400"),
            FormatModel(price = "0.2547185", digits = 6, expected = "$0.254719"),
            FormatModel(price = "0.000123456", digits = 8, expected = "$0.00012346"),
            FormatModel(price = "12.4", digits = 2, expected = "$12.40"),
        )
    }

    data class Model(val reference: String?, val expected: Int)

    data class FormatModel(val price: String, val digits: Int, val expected: String)
}