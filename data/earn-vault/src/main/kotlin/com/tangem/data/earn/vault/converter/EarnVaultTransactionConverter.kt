package com.tangem.data.earn.vault.converter

import arrow.core.Either
import arrow.core.raise.either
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
import com.tangem.utils.converter.Converter
import kotlinx.datetime.Instant
import java.math.BigDecimal
import javax.inject.Inject

internal class EarnVaultTransactionConverter @Inject constructor() :
    Converter<EarnVaultTransactionConverter.Input, Either<EarnVaultError.Parsing, EarnVaultTransaction>> {

    override fun convert(value: Input): Either<EarnVaultError.Parsing, EarnVaultTransaction> = either {
        val dto = value.dto
        // Only shown to the user: a malformed date must not hide the transaction's status from the tracker
        val expectedBy = dto.expectedBy?.let(::instantOrNull)
        EarnVaultTransaction(
            id = dto.id,
            vaultId = dto.vaultId,
            type = dto.type.toDomain(),
            amount = amountOf(dto.amount, value.decimals).bind(),
            receivedAmount = dto.receivedAmount?.let { amountOf(it, value.decimals).bind() },
            status = dto.status.toDomain(),
            txHash = dto.txHash,
            settlementTxHash = dto.settlementTxHash,
            expectedBy = expectedBy,
            completedAt = dto.completedAt?.let(::instantOrNull),
            errorCode = dto.errorCode?.toDomain() ?: EarnVaultTransactionErrorCode.UNKNOWN,
            isQueued = isQueued(dto.withdrawMode, expectedBy),
        )
    }

    /** An instant withdrawal may carry a settlement time too, so it decides only when the mode is unknown */
    private fun isQueued(mode: EarnVaultModeDto?, expectedBy: Instant?): Boolean = when (mode) {
        EarnVaultModeDto.QUEUED -> true
        EarnVaultModeDto.INSTANT -> false
        EarnVaultModeDto.UNKNOWN, null -> expectedBy != null
    }

    private fun instantOrNull(value: String): Instant? = runCatching { Instant.parse(value) }.getOrNull()

    private fun amountOf(minUnits: String, decimals: Int): Either<EarnVaultError.Parsing, BigDecimal> =
        EarnVaultAmounts.fromMinUnits(minUnits, decimals)
            .mapLeft { EarnVaultError.Parsing(IllegalArgumentException(it.reason)) }

    private fun EarnVaultTransactionTypeDto.toDomain() = when (this) {
        EarnVaultTransactionTypeDto.DEPOSIT -> EarnVaultTransactionType.DEPOSIT
        EarnVaultTransactionTypeDto.WITHDRAW -> EarnVaultTransactionType.WITHDRAW
        EarnVaultTransactionTypeDto.UNWRAP -> EarnVaultTransactionType.UNWRAP
        EarnVaultTransactionTypeDto.UNKNOWN -> EarnVaultTransactionType.UNKNOWN
    }

    private fun EarnVaultTransactionStatusDto.toDomain() = when (this) {
        EarnVaultTransactionStatusDto.SUBMITTED -> EarnVaultTransactionStatus.SUBMITTED
        EarnVaultTransactionStatusDto.WITHDRAWAL_IN_PROGRESS -> EarnVaultTransactionStatus.WITHDRAWAL_IN_PROGRESS
        EarnVaultTransactionStatusDto.COMPLETED -> EarnVaultTransactionStatus.COMPLETED
        EarnVaultTransactionStatusDto.RETURNED -> EarnVaultTransactionStatus.RETURNED
        EarnVaultTransactionStatusDto.FAILED -> EarnVaultTransactionStatus.FAILED
        EarnVaultTransactionStatusDto.REPLACED -> EarnVaultTransactionStatus.REPLACED
        EarnVaultTransactionStatusDto.UNKNOWN -> EarnVaultTransactionStatus.UNKNOWN
    }

    private fun EarnVaultTransactionErrorCodeDto.toDomain() = when (this) {
        EarnVaultTransactionErrorCodeDto.DROPPED -> EarnVaultTransactionErrorCode.DROPPED
        EarnVaultTransactionErrorCodeDto.NOT_SENT -> EarnVaultTransactionErrorCode.NOT_SENT
        EarnVaultTransactionErrorCodeDto.UNKNOWN -> EarnVaultTransactionErrorCode.UNKNOWN
    }

    /** @property decimals of the market token, the unit of the transaction's amounts */
    data class Input(
        val dto: EarnVaultTransactionDto,
        val decimals: Int,
    )
}