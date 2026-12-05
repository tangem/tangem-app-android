package com.tangem.data.earn.vault.converter

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.VALID_ADDRESS
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createRegistration
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.grow.datasource.earnvault.models.EarnVaultFeeModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultRegisterTransactionsBody
import com.tangem.grow.datasource.earnvault.models.EarnVaultSignedTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

internal class EarnVaultRegistrationConverterTest {

    private val converter = EarnVaultRegistrationConverter()

    @Test
    fun `GIVEN a signed batch WHEN convert THEN it is a body with eth fees and every step`() {
        // Act
        val actual = converter.convert(createRegistration())

        // Assert
        val expected = EarnVaultRegisterTransactionsBody(
            vaultId = "gteth",
            network = "ethereum",
            address = VALID_ADDRESS,
            batchId = "batch-1",
            feeMode = EarnVaultFeeModeDto.ETH,
            transactions = listOf(
                EarnVaultSignedTransactionDto(
                    stepType = EarnVaultStepTypeDto.APPROVE,
                    txHash = "0x01",
                    rawTransaction = "0xa1",
                    nonce = 4,
                ),
                EarnVaultSignedTransactionDto(
                    stepType = EarnVaultStepTypeDto.DEPOSIT,
                    txHash = "0x02",
                    rawTransaction = "0xa2",
                    nonce = 5,
                ),
            ),
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NonceRange {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a nonce outside the wire range WHEN convert THEN InvalidPreparation`(nonce: BigInteger) {
            // Arrange
            val registration = createRegistration(transactions = listOf(createSignedStep(nonce = nonce)))

            // Act
            val actual = converter.convert(registration)

            // Assert
            assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation("Nonce $nonce is out of range").left())
        }

        private fun provideTestModels() = listOf(BigInteger.valueOf(Long.MAX_VALUE).inc(), BigInteger.ONE.negate())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StepTypes {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a step type WHEN convert THEN it is sent as its wire value`(model: StepTypeModel) {
            // Arrange
            val registration = createRegistration(transactions = listOf(createSignedStep(type = model.type)))

            // Act
            val actual = converter.convert(registration)

            // Assert
            assertThat(actual.getOrNull()?.transactions?.single()?.stepType).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StepTypeModel(EarnVaultStepType.WRAP, EarnVaultStepTypeDto.WRAP),
            StepTypeModel(EarnVaultStepType.APPROVE, EarnVaultStepTypeDto.APPROVE),
            StepTypeModel(EarnVaultStepType.DEPOSIT, EarnVaultStepTypeDto.DEPOSIT),
            StepTypeModel(EarnVaultStepType.REDEEM, EarnVaultStepTypeDto.REDEEM),
            StepTypeModel(EarnVaultStepType.WITHDRAW, EarnVaultStepTypeDto.WITHDRAW),
            StepTypeModel(EarnVaultStepType.REQUEST_REDEEM, EarnVaultStepTypeDto.REQUEST_REDEEM),
            StepTypeModel(EarnVaultStepType.UNWRAP, EarnVaultStepTypeDto.UNWRAP),
        )
    }

    data class StepTypeModel(val type: EarnVaultStepType, val expected: EarnVaultStepTypeDto) {
        override fun toString(): String = type.name
    }
}