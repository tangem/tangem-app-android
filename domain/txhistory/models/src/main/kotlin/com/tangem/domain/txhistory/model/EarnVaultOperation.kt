package com.tangem.domain.txhistory.model

import java.math.BigDecimal

data class EarnVaultOperation(
    val id: String,
    val vaultId: String,
    val type: Type,
    val status: Status,
    /** Already scaled by token decimals. */
    val amount: BigDecimal,
    val receivedAmount: BigDecimal?,
    val txHash: String?,
    val stepTxHashes: List<String>,
    val settlementTxHash: String?,
    val isQueued: Boolean,
    val submittedAtMillis: Long,
    val expectedByMillis: Long?,
) {

    enum class Type { DEPOSIT, WITHDRAW, UNWRAP }

    enum class Status { SUBMITTED, WITHDRAWAL_IN_PROGRESS, COMPLETED, RETURNED, FAILED }

    /** The settlement is sent by the vault's keeper, not the wallet */
    val userSignedHashes: List<String> get() = listOfNotNull(txHash) + stepTxHashes

    val hashes: List<String> get() = userSignedHashes + listOfNotNull(settlementTxHash)
}