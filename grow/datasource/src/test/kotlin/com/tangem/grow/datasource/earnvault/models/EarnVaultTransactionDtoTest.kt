package com.tangem.grow.datasource.earnvault.models

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import kotlinx.serialization.decodeFromString
import org.junit.jupiter.api.Test

internal class EarnVaultTransactionDtoTest {

    private val json = NetworkJsonFactory.create()

    @Test
    fun `GIVEN row without steps settlementTxHash withdrawMode WHEN decode THEN fields are null`() {
        // Arrange
        val body = row(extra = "")

        // Act
        val actual = json.decodeFromString<EarnVaultTransactionDto>(body)

        // Assert
        assertThat(actual).isEqualTo(baseDto())
    }

    @Test
    fun `GIVEN row with steps and settlement WHEN decode THEN fields are parsed`() {
        // Arrange
        val body = row(
            extra = """
                ,"steps":[{"stepType":"wrap","txHash":"0xA"},{"stepType":"deposit","txHash":"0xB"}],
                "settlementTxHash":"0xC",
                "withdrawMode":"queued"
            """.trimIndent(),
        )
        val expected = baseDto().copy(
            steps = listOf(
                EarnVaultTransactionStepDto(stepType = EarnVaultStepTypeDto.WRAP, txHash = "0xA"),
                EarnVaultTransactionStepDto(stepType = EarnVaultStepTypeDto.DEPOSIT, txHash = "0xB"),
            ),
            settlementTxHash = "0xC",
            withdrawMode = EarnVaultModeDto.QUEUED,
        )

        // Act
        val actual = json.decodeFromString<EarnVaultTransactionDto>(body)

        // Assert
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN row with updatedAt WHEN decode THEN field is parsed`() {
        // Arrange
        val body = row(extra = ""","updatedAt":"2026-12-02T10:15:30.123Z"""")
        val expected = baseDto().copy(updatedAt = "2026-12-02T10:15:30.123Z")

        // Act
        val actual = json.decodeFromString<EarnVaultTransactionDto>(body)

        // Assert
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN unknown withdrawMode WHEN decode THEN null`() {
        // Arrange
        val body = row(extra = ""","withdrawMode":"teleport"""")

        // Act
        val actual = json.decodeFromString<EarnVaultTransactionDto>(body)

        // Assert
        assertThat(actual.withdrawMode).isNull()
    }

    @Test
    fun `GIVEN unknown stepType WHEN decode THEN step type is UNKNOWN`() {
        // Arrange
        val body = row(extra = ""","steps":[{"stepType":"teleport","txHash":"0xA"}]""")
        val expected = baseDto().copy(
            steps = listOf(EarnVaultTransactionStepDto(stepType = EarnVaultStepTypeDto.UNKNOWN, txHash = "0xA")),
        )

        // Act
        val actual = json.decodeFromString<EarnVaultTransactionDto>(body)

        // Assert
        assertThat(actual).isEqualTo(expected)
    }

    private fun baseDto() = EarnVaultTransactionDto(
        id = "t1",
        vaultId = "v1",
        network = "ethereum",
        type = EarnVaultTransactionTypeDto.DEPOSIT,
        amount = "1",
        receivedAmount = null,
        status = EarnVaultTransactionStatusDto.SUBMITTED,
        txHash = "0xH",
        submittedAt = "2026-11-01T00:00:00Z",
        confirmedAt = null,
        completedAt = null,
        expectedBy = null,
    )

    private fun row(extra: String) = """
        {"id":"t1","vaultId":"v1","network":"ethereum","type":"deposit","amount":"1","receivedAmount":null,
        "status":"submitted","txHash":"0xH","submittedAt":"2026-11-01T00:00:00Z","confirmedAt":null,
        "completedAt":null,"expectedBy":null$extra}
    """.trimIndent()
}