package com.tangem.data.earn.vault.converter

import arrow.core.left
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class EarnVaultAmountsTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FromMinUnitsAccepted {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN unsigned integer WHEN fromMinUnits THEN amount in token units`(model: FromMinUnitsModel) {
            // Act
            val actual = EarnVaultAmounts.fromMinUnits(model.minUnits, model.decimals)

            // Assert
            assertThat(actual.getOrNull()).isEquivalentAccordingToCompareTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            FromMinUnitsModel("2500000", 6, BigDecimal("2.5")),
            FromMinUnitsModel("0", 18, BigDecimal.ZERO),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class FromMinUnitsRejected {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN not an unsigned integer WHEN fromMinUnits THEN rejected`(minUnits: String) {
            // Act
            val actual = EarnVaultAmounts.fromMinUnits(minUnits, decimals = 6)

            // Assert
            val expected = EarnVaultError.InvalidPreparation("Amount $minUnits is not an unsigned integer")
            assertThat(actual).isEqualTo(expected.left())
        }

        private fun provideTestModels() = listOf("", "+500", "-5", "0.5", "5e17")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToMinUnitsAccepted {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN positive amount within decimals WHEN toMinUnits THEN whole minimal units`(model: ToMinUnitsModel) {
            // Act
            val actual = EarnVaultAmounts.toMinUnits(model.amount, model.decimals)

            // Assert
            assertThat(actual.getOrNull()).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            ToMinUnitsModel(BigDecimal("2.5"), 6, "2500000"),
            ToMinUnitsModel(BigDecimal("0.000000000000000001"), 18, "1"),
            ToMinUnitsModel(BigDecimal("1.500000"), 2, "150"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToMinUnitsRejected {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN non positive or too fine amount WHEN toMinUnits THEN rejected`(amount: BigDecimal) {
            // Act
            val actual = EarnVaultAmounts.toMinUnits(amount, decimals = 6)

            // Assert
            val expected = EarnVaultError.InvalidPreparation(
                "Amount $amount is not a positive whole number of minimal units",
            )
            assertThat(actual).isEqualTo(expected.left())
        }

        private fun provideTestModels() = listOf(BigDecimal.ZERO, BigDecimal("-1"), BigDecimal("0.0000001"))
    }

    data class FromMinUnitsModel(val minUnits: String, val decimals: Int, val expected: BigDecimal)

    data class ToMinUnitsModel(val amount: BigDecimal, val decimals: Int, val expected: String)
}