package com.tangem.data.earn.vault.converter

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createTransactionDto
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionErrorCode
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionErrorCodeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStatusDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionTypeDto
import com.tangem.test.core.ProvideTestModels
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnVaultTransactionConverterTest {

    private val converter = EarnVaultTransactionConverter()

    @Test
    fun `GIVEN full transaction dto WHEN convert THEN all fields mapped`() {
        // Arrange
        val dto = createTransactionDto(
            type = EarnVaultTransactionTypeDto.WITHDRAW,
            amount = "1500000000000000000",
            receivedAmount = "1490000000000000000",
            status = EarnVaultTransactionStatusDto.COMPLETED,
            expectedBy = "2026-11-25T10:00:00Z",
            completedAt = "2026-11-26T12:30:00Z",
            errorCode = EarnVaultTransactionErrorCodeDto.NOT_SENT,
            settlementTxHash = "0x03",
        )
        val expected = EarnVaultTransaction(
            id = "tx-1",
            vaultId = "gteth",
            type = EarnVaultTransactionType.WITHDRAW,
            amount = BigDecimal("1.500000000000000000"),
            receivedAmount = BigDecimal("1.490000000000000000"),
            status = EarnVaultTransactionStatus.COMPLETED,
            txHash = "0x02",
            settlementTxHash = "0x03",
            expectedBy = Instant.parse("2026-11-25T10:00:00Z"),
            completedAt = Instant.parse("2026-11-26T12:30:00Z"),
            errorCode = EarnVaultTransactionErrorCode.NOT_SENT,
            isQueued = true,
        )

        // Act
        val actual = converter.convert(input(dto))

        // Assert
        assertThat(actual).isEqualTo(expected.right())
    }

    @ParameterizedTest
    @MethodSource("provideQueuedModels")
    fun `GIVEN withdraw mode and settlement time WHEN convert THEN queued only when the mode says so`(
        model: QueuedModel,
    ) {
        // Arrange
        val dto = createTransactionDto(expectedBy = model.expectedBy, withdrawMode = model.mode)

        // Act
        val actual = converter.convert(input(dto)).getOrNull()?.isQueued

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class QueuedModel(val mode: EarnVaultModeDto?, val expectedBy: String?, val expected: Boolean)

    private fun provideQueuedModels() = listOf(
        QueuedModel(mode = EarnVaultModeDto.QUEUED, expectedBy = null, expected = true),
        QueuedModel(mode = EarnVaultModeDto.INSTANT, expectedBy = "2026-11-25T10:00:00Z", expected = false),
        QueuedModel(mode = EarnVaultModeDto.UNKNOWN, expectedBy = "2026-11-25T10:00:00Z", expected = true),
        QueuedModel(mode = null, expectedBy = "2026-11-25T10:00:00Z", expected = true),
        QueuedModel(mode = null, expectedBy = null, expected = false),
        QueuedModel(mode = null, expectedBy = "tomorrow", expected = false),
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN backend status WHEN convert THEN status mapped`(model: StatusModel) {
        // Act
        val actual = converter.convert(input(createTransactionDto(status = model.dto)))

        // Assert
        assertThat(actual).isEqualTo(createTransaction(status = model.expected).right())
    }

    @ParameterizedTest
    @MethodSource("provideErrorCodeModels")
    fun `GIVEN backend error code WHEN convert THEN code mapped`(model: ErrorCodeModel) {
        // Act
        val actual = converter.convert(input(createTransactionDto(errorCode = model.dto)))

        // Assert
        assertThat(actual).isEqualTo(createTransaction(errorCode = model.expected).right())
    }

    @ParameterizedTest
    @ValueSource(strings = ["1.5", "-1", ""])
    fun `GIVEN amount not an unsigned integer WHEN convert THEN parsing error`(amount: String) {
        // Act
        val actual = converter.convert(input(createTransactionDto(amount = amount)))

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(EarnVaultError.Parsing::class.java)
    }

    @ParameterizedTest
    @MethodSource("provideMalformedDateModels")
    fun `GIVEN malformed date WHEN convert THEN transaction converted without it`(model: MalformedDateModel) {
        // Act
        val actual = converter.convert(input(model.dto))

        // Assert
        assertThat(actual).isEqualTo(createTransaction().right())
    }

    data class MalformedDateModel(val field: String, val dto: EarnVaultTransactionDto) {
        override fun toString(): String = field
    }

    private fun provideMalformedDateModels() = listOf(
        MalformedDateModel(field = "expectedBy", dto = createTransactionDto(expectedBy = "tomorrow")),
        MalformedDateModel(field = "completedAt", dto = createTransactionDto(completedAt = "tomorrow")),
    )

    data class ErrorCodeModel(val dto: EarnVaultTransactionErrorCodeDto?, val expected: EarnVaultTransactionErrorCode) {
        override fun toString(): String = "$dto -> $expected"
    }

    private fun provideErrorCodeModels() = listOf(
        ErrorCodeModel(EarnVaultTransactionErrorCodeDto.DROPPED, EarnVaultTransactionErrorCode.DROPPED),
        ErrorCodeModel(EarnVaultTransactionErrorCodeDto.NOT_SENT, EarnVaultTransactionErrorCode.NOT_SENT),
        ErrorCodeModel(EarnVaultTransactionErrorCodeDto.UNKNOWN, EarnVaultTransactionErrorCode.UNKNOWN),
        ErrorCodeModel(null, EarnVaultTransactionErrorCode.UNKNOWN),
    )

    private fun input(dto: EarnVaultTransactionDto) = EarnVaultTransactionConverter.Input(dto = dto, decimals = 18)

    private fun createTransaction(
        status: EarnVaultTransactionStatus = EarnVaultTransactionStatus.SUBMITTED,
        expectedBy: Instant? = null,
        errorCode: EarnVaultTransactionErrorCode = EarnVaultTransactionErrorCode.UNKNOWN,
    ) = EarnVaultTransaction(
        id = "tx-1",
        vaultId = "gteth",
        type = EarnVaultTransactionType.DEPOSIT,
        amount = BigDecimal("1E-18"),
        receivedAmount = null,
        status = status,
        txHash = "0x02",
        settlementTxHash = null,
        expectedBy = expectedBy,
        completedAt = null,
        errorCode = errorCode,
    )

    data class StatusModel(val dto: EarnVaultTransactionStatusDto, val expected: EarnVaultTransactionStatus) {
        override fun toString(): String = "$dto -> $expected"
    }

    private fun provideTestModels() = listOf(
        StatusModel(EarnVaultTransactionStatusDto.SUBMITTED, EarnVaultTransactionStatus.SUBMITTED),
        StatusModel(
            EarnVaultTransactionStatusDto.WITHDRAWAL_IN_PROGRESS,
            EarnVaultTransactionStatus.WITHDRAWAL_IN_PROGRESS,
        ),
        StatusModel(EarnVaultTransactionStatusDto.COMPLETED, EarnVaultTransactionStatus.COMPLETED),
        StatusModel(EarnVaultTransactionStatusDto.RETURNED, EarnVaultTransactionStatus.RETURNED),
        StatusModel(EarnVaultTransactionStatusDto.FAILED, EarnVaultTransactionStatus.FAILED),
        StatusModel(EarnVaultTransactionStatusDto.REPLACED, EarnVaultTransactionStatus.REPLACED),
        StatusModel(EarnVaultTransactionStatusDto.UNKNOWN, EarnVaultTransactionStatus.UNKNOWN),
    )
}