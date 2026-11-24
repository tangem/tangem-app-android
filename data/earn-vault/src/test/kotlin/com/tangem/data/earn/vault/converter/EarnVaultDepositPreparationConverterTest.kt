package com.tangem.data.earn.vault.converter

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPrepareResponse
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultError
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class EarnVaultDepositPreparationConverterTest {

    private val batchConverter = EarnVaultBatchConverter()
    private val converter = EarnVaultDepositPreparationConverter(batchConverter)

    @Test
    fun `GIVEN valid batch WHEN convert THEN preparation carries the requested amount`() {
        // Arrange
        val response = createPrepareResponse()

        // Act
        val actual = converter.convert(EarnVaultDepositPreparationConverter.Input(response, BigDecimal("2.5")))

        // Assert
        val expected = EarnVaultDepositPreparation(
            batch = batchConverter.convert(response).getOrNull()!!,
            amount = BigDecimal("2.5"),
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    @Test
    fun `GIVEN batch without steps WHEN convert THEN rejected with reason`() {
        // Arrange
        val response = createPrepareResponse(steps = emptyList())

        // Act
        val actual = converter.convert(EarnVaultDepositPreparationConverter.Input(response, BigDecimal.ONE))

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation("No steps").left())
    }
}