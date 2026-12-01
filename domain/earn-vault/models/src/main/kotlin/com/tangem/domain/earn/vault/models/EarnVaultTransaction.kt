package com.tangem.domain.earn.vault.models

import kotlinx.datetime.Instant
import java.math.BigDecimal

/** @property txHash stays null on a gasless batch until the gasless service returns it */
data class EarnVaultTransaction(
    val id: String,
    val type: EarnVaultTransactionType,
    val amount: BigDecimal,
    val receivedAmount: BigDecimal?,
    val status: EarnVaultTransactionStatus,
    val txHash: String?,
    val expectedBy: Instant?,
    val errorCode: EarnVaultTransactionErrorCode,
)

enum class EarnVaultTransactionType {
    DEPOSIT,
    WITHDRAW,
    UNWRAP,
    UNKNOWN,
}

enum class EarnVaultTransactionStatus {
    SUBMITTED,
    WITHDRAWAL_IN_PROGRESS,
    COMPLETED,
    RETURNED,
    FAILED,
    REPLACED,
    UNKNOWN,
    ;

    val isFinal: Boolean get() = this == COMPLETED || this == RETURNED || this == FAILED
}

enum class EarnVaultTransactionErrorCode {
    DROPPED,
    NOT_SENT,
    UNKNOWN,
}