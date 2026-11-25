package com.tangem.data.earn.vault.converter

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.VALID_ADDRESS
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPrepareResponse
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createStepDto
import com.tangem.domain.earn.vault.models.EarnVaultBatch
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPrepareResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

internal class EarnVaultBatchConverterTest {

    private val converter = EarnVaultBatchConverter()

    @Test
    fun `GIVEN steps in reverse order WHEN convert THEN steps are sorted by index`() {
        // Arrange
        val response = createPrepareResponse(
            steps = listOf(
                createStepDto(index = 1, type = EarnVaultStepTypeDto.DEPOSIT, data = "0xaabbccdd", gasLimit = "2"),
                createStepDto(index = 0, type = EarnVaultStepTypeDto.APPROVE, data = "0x095ea7b3", gasLimit = "1"),
            ),
        )

        // Act
        val actual = converter.convert(response)

        // Assert
        val expected = EarnVaultBatch(
            batchId = "batch-1",
            mode = EarnVaultMode.INSTANT,
            steps = listOf(
                EarnVaultStep(
                    type = EarnVaultStepType.APPROVE,
                    to = VALID_ADDRESS,
                    data = byteArrayOf(0x09, 0x5e, 0xa7.toByte(), 0xb3.toByte()),
                    gasLimit = BigInteger.ONE,
                    chainId = 1,
                ),
                EarnVaultStep(
                    type = EarnVaultStepType.DEPOSIT,
                    to = VALID_ADDRESS,
                    data = byteArrayOf(0xaa.toByte(), 0xbb.toByte(), 0xcc.toByte(), 0xdd.toByte()),
                    gasLimit = BigInteger.TWO,
                    chainId = 1,
                ),
            ),
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    @Test
    fun `GIVEN queued mode WHEN convert THEN mode is queued`() {
        // Arrange
        val response = createPrepareResponse(mode = EarnVaultModeDto.QUEUED)

        // Act
        val actual = converter.convert(response)

        // Assert
        val expected = EarnVaultBatch(
            batchId = "batch-1",
            mode = EarnVaultMode.QUEUED,
            steps = listOf(
                EarnVaultStep(
                    type = EarnVaultStepType.DEPOSIT,
                    to = VALID_ADDRESS,
                    data = byteArrayOf(0x09, 0x5e, 0xa7.toByte(), 0xb3.toByte(), 0xaa.toByte(), 0xbb.toByte()),
                    gasLimit = BigInteger("100000"),
                    chainId = 1,
                ),
            ),
        )
        assertThat(actual).isEqualTo(expected.right())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Rejections {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN malformed response WHEN convert THEN rejected with reason`(model: RejectModel) {
            // Act
            val actual = converter.convert(model.response)

            // Assert
            assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation(model.reason).left())
        }

        private fun provideTestModels(): List<RejectModel> {
            fun one(name: String, step: EarnVaultStepDto, reason: String) =
                RejectModel(name, createPrepareResponse(steps = listOf(step)), "Step ${step.index}: $reason")

            return listOf(
                one(
                    name = "non-EVM chain family",
                    step = createStepDto(chainFamily = EarnVaultChainFamilyDto.UNKNOWN),
                    reason = "not an EVM step",
                ),
                one("unknown type", createStepDto(type = EarnVaultStepTypeDto.UNKNOWN), "type UNKNOWN is not accepted"),
                one("wrap type", createStepDto(type = EarnVaultStepTypeDto.WRAP), "type WRAP is not accepted"),
                one("unwrap type", createStepDto(type = EarnVaultStepTypeDto.UNWRAP), "type UNWRAP is not accepted"),
                one("short address", createStepDto(to = "0x1234"), "invalid address"),
                one("unknown chain id", createStepDto(chainId = 999_999_999), "unknown chain id 999999999"),
                one("data 0x", createStepDto(data = "0x"), "invalid call data"),
                one("data 0x00", createStepDto(data = "0x00"), "invalid call data"),
                one("data without prefix", createStepDto(data = "095ea7b3"), "invalid call data"),
                one("data odd length", createStepDto(data = "0x095ea7b"), "invalid call data"),
                one("data not hex", createStepDto(data = "0xzz"), "invalid call data"),
                one("gas limit zero", createStepDto(gasLimit = "0"), "gas limit is not a positive integer"),
                one("gas limit empty", createStepDto(gasLimit = ""), "gas limit is not a positive integer"),
                one("gas limit fractional", createStepDto(gasLimit = "1.5"), "gas limit is not a positive integer"),
                one("value empty", createStepDto(value = ""), "value is not zero"),
                one("value plus zero", createStepDto(value = "+0"), "value is not zero"),
                one("value negative", createStepDto(value = "-1"), "value is not zero"),
                one("value non-zero", createStepDto(value = "1000000000000000000"), "value is not zero"),
                RejectModel(
                    name = "single step with index 1",
                    response = createPrepareResponse(steps = listOf(createStepDto(index = 1))),
                    reason = "Step indexes are not 0..0",
                ),
                RejectModel(
                    name = "duplicated indexes",
                    response = createPrepareResponse(
                        steps = listOf(createStepDto(index = 0), createStepDto(index = 0)),
                    ),
                    reason = "Step indexes are not 0..1",
                ),
                RejectModel("no steps", createPrepareResponse(steps = emptyList()), "No steps"),
                RejectModel("unknown mode", createPrepareResponse(mode = EarnVaultModeDto.UNKNOWN), "Unknown mode"),
            )
        }
    }

    internal data class RejectModel(val name: String, val response: EarnVaultPrepareResponse, val reason: String) {
        override fun toString() = name
    }
}