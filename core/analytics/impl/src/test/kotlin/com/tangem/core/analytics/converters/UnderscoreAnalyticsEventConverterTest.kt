package com.tangem.core.analytics.converters

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class UnderscoreAnalyticsEventConverterTest {

    private val converter = UnderscoreAnalyticsEventConverter()

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ConvertEventName {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN event name WHEN convertEventName THEN returns underscored name`(model: ConvertModel) {
            // Act
            val actual = converter.convertEventName(model.input)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            ConvertModel(input = "[Basic] Balance Loaded", expected = "Basic_Balance_Loaded"),
            ConvertModel(input = "already_underscored", expected = "already_underscored"),
            ConvertModel(input = "Token - Swap / Send", expected = "Token_Swap_Send"),
            ConvertModel(input = "!!!", expected = ""),
            ConvertModel(input = "a".repeat(41), expected = "a".repeat(40)),
        )
    }

    @Nested
    inner class ConvertEventParams {

        @Test
        fun `GIVEN params WHEN convertEventParams THEN converts keys and values`() {
            // Arrange
            val params = mapOf("Error Code" to "Not enough [balance]")

            // Act
            val actual = converter.convertEventParams(params)

            // Assert
            assertThat(actual).isEqualTo(mapOf("Error_Code" to "Not_enough_balance"))
        }

        @Test
        fun `GIVEN long key and value WHEN convertEventParams THEN key is cut to 40 and value to 100 chars`() {
            // Arrange
            val params = mapOf("k".repeat(41) to "v".repeat(101))

            // Act
            val actual = converter.convertEventParams(params)

            // Assert
            assertThat(actual).isEqualTo(mapOf("k".repeat(40) to "v".repeat(100)))
        }
    }

    @Nested
    inner class MergeEventParams {

        @Test
        fun `GIVEN string and numeric params WHEN mergeEventParams THEN converts keys and preserves numbers`() {
            // Arrange
            val params = mapOf("Error Code" to "Not enough")
            val numericParams = mapOf("Amount USD" to 12.5, "k".repeat(41) to 1.0)

            // Act
            val actual = converter.mergeEventParams(params = params, numericParams = numericParams)

            // Assert
            assertThat(actual).isEqualTo(
                mapOf(
                    "Error_Code" to "Not_enough",
                    "Amount_USD" to 12.5,
                    "k".repeat(40) to 1.0,
                ),
            )
        }

        @Test
        fun `GIVEN non-finite numeric params WHEN mergeEventParams THEN omits NaN and infinities`() {
            // Arrange
            val numericParams = mapOf(
                "Amount USD" to 10.0,
                "Bad NaN" to Double.NaN,
                "Bad Inf" to Double.POSITIVE_INFINITY,
                "Bad Neg Inf" to Double.NEGATIVE_INFINITY,
            )

            // Act
            val actual = converter.mergeEventParams(params = emptyMap(), numericParams = numericParams)

            // Assert
            assertThat(actual).isEqualTo(mapOf("Amount_USD" to 10.0))
        }

        @Test
        fun `GIVEN duplicate key in string and numeric params WHEN mergeEventParams THEN numeric value wins`() {
            // Arrange
            val params = mapOf("Amount USD" to "10")
            val numericParams = mapOf("Amount USD" to 10.5)

            // Act
            val actual = converter.mergeEventParams(params = params, numericParams = numericParams)

            // Assert
            assertThat(actual).isEqualTo(mapOf("Amount_USD" to 10.5))
        }
    }

    data class ConvertModel(val input: String, val expected: String)
}