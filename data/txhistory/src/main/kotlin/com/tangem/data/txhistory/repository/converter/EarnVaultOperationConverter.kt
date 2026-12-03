package com.tangem.data.txhistory.repository.converter

import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStatusDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionTypeDto
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import com.tangem.utils.safeValueOf
import com.tangem.utils.converter.Converter

/** `null` for a row whose type or status the history does not show (`REPLACED`, `UNKNOWN`) */
internal class EarnVaultOperationConverter : Converter<EarnVaultTransactionEntity, EarnVaultOperation?> {

    override fun convert(value: EarnVaultTransactionEntity): EarnVaultOperation? {
        val type = safeValueOf(value.type, EarnVaultTransactionTypeDto.UNKNOWN).toDomain() ?: return null
        val status = safeValueOf(value.status, EarnVaultTransactionStatusDto.UNKNOWN).toDomain() ?: return null
        val amount = value.amount.toBigDecimalOrNull()?.movePointLeft(value.tokenDecimals) ?: return null
        val withdrawMode = value.withdrawMode?.let { safeValueOf(it, EarnVaultModeDto.UNKNOWN) }?.toDomain()

        return EarnVaultOperation(
            id = value.id,
            vaultId = value.vaultId,
            type = type,
            status = status,
            amount = amount,
            receivedAmount = value.receivedAmount?.toBigDecimalOrNull()?.movePointLeft(value.tokenDecimals),
            txHash = value.txHash,
            stepTxHashes = value.stepTxHashes
                .split(EarnVaultTransactionEntity.HASH_SEPARATOR)
                .filter(String::isNotEmpty),
            settlementTxHash = value.settlementTxHash,
            isQueued = withdrawMode == EarnVaultMode.QUEUED || withdrawMode == null && value.expectedByMillis != null,
            submittedAtMillis = value.submittedAtMillis,
            expectedByMillis = value.expectedByMillis,
        )
    }

    private fun EarnVaultTransactionTypeDto.toDomain(): EarnVaultOperation.Type? = when (this) {
        EarnVaultTransactionTypeDto.DEPOSIT -> EarnVaultOperation.Type.DEPOSIT
        EarnVaultTransactionTypeDto.WITHDRAW -> EarnVaultOperation.Type.WITHDRAW
        EarnVaultTransactionTypeDto.UNWRAP -> EarnVaultOperation.Type.UNWRAP
        EarnVaultTransactionTypeDto.UNKNOWN -> null
    }

    private fun EarnVaultTransactionStatusDto.toDomain(): EarnVaultOperation.Status? = when (this) {
        EarnVaultTransactionStatusDto.SUBMITTED -> EarnVaultOperation.Status.SUBMITTED
        EarnVaultTransactionStatusDto.WITHDRAWAL_IN_PROGRESS -> EarnVaultOperation.Status.WITHDRAWAL_IN_PROGRESS
        EarnVaultTransactionStatusDto.COMPLETED -> EarnVaultOperation.Status.COMPLETED
        EarnVaultTransactionStatusDto.RETURNED -> EarnVaultOperation.Status.RETURNED
        EarnVaultTransactionStatusDto.FAILED -> EarnVaultOperation.Status.FAILED
        EarnVaultTransactionStatusDto.REPLACED,
        EarnVaultTransactionStatusDto.UNKNOWN,
        -> null
    }

    private fun EarnVaultModeDto.toDomain(): EarnVaultMode? = when (this) {
        EarnVaultModeDto.INSTANT -> EarnVaultMode.INSTANT
        EarnVaultModeDto.QUEUED -> EarnVaultMode.QUEUED
        EarnVaultModeDto.UNKNOWN -> null
    }
}