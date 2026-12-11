package com.tangem.data.earn.vault.converter

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPrepareResponse
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPrepareResponse
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger

internal class EarnVaultWithdrawPreparationConverterTest {

    private val batchConverter = EarnVaultBatchConverter()
    private val converter = EarnVaultWithdrawPreparationConverter(batchConverter)

    @Test
    fun `GIVEN amounts in minimal units WHEN convert THEN amounts are in token units and min also in units`() {
        // Arrange
        val response = createPrepareResponse()
            .copy(expectedAmount = "1500000", minAmount = "1400000", unwrapAmount = "5")

        // Act
        val actual = converter.convert(EarnVaultWithdrawPreparationConverter.Input(response, decimals = 6))

        // Assert
        val expected = EarnVaultWithdrawPreparation(
            batch = batchConverter.convert(response).getOrNull()!!,
            expectedAmount = BigDecimal("1.500000"),
            minAmount = BigDecimal("1.400000"),
            minAmountUnits = BigInteger("1400000"),
            unwrapAmount = BigDecimal("0.000005"),
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Rejections {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN missing or malformed amounts or batch WHEN convert THEN rejected with reason`(model: RejectModel) {
            // Act
            val actual = converter.convert(EarnVaultWithdrawPreparationConverter.Input(model.response, decimals = 6))

            // Assert
            assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation(model.reason).left())
        }

        private fun provideTestModels() = listOf(
            RejectModel(
                name = "no expected amount",
                response = createPrepareResponse().copy(expectedAmount = null, minAmount = "1"),
                reason = "Withdrawal amounts are missing",
            ),
            RejectModel(
                name = "no min amount",
                response = createPrepareResponse().copy(expectedAmount = "1", minAmount = null),
                reason = "Withdrawal amounts are missing",
            ),
            RejectModel(
                name = "negative min amount",
                response = createPrepareResponse().copy(expectedAmount = "1", minAmount = "-1"),
                reason = "Amount -1 is not an unsigned integer",
            ),
            RejectModel(
                name = "fractional unwrap amount",
                response = createPrepareResponse().copy(expectedAmount = "1", minAmount = "1", unwrapAmount = "0.5"),
                reason = "Amount 0.5 is not an unsigned integer",
            ),
            RejectModel(
                name = "malformed batch",
                response = createPrepareResponse(mode = EarnVaultModeDto.UNKNOWN)
                    .copy(expectedAmount = "1", minAmount = "1"),
                reason = "Unknown mode",
            ),
        )
    }

    internal data class RejectModel(val name: String, val response: EarnVaultPrepareResponse, val reason: String) {
        override fun toString() = name
    }
}