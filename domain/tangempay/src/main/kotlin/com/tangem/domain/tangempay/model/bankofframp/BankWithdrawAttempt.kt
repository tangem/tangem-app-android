package com.tangem.domain.tangempay.model.bankofframp

import java.math.BigDecimal
import java.math.BigInteger

data class BankWithdrawAttempt(
    val id: String,
    val productInstanceId: String,
    val idempotencyKey: String,
    val rail: BankRail?,
    val bankAccountId: String,
    val isRecipientSaved: Boolean,
    val depositAddress: String,
    val amount: BigDecimal,
    val fee: BigDecimal,
    val accountAddress: String,
    val executorNonce: BigInteger,
    val eip712Hash: String,
    val signedAtMillis: Long,
    val txHash: String?,
    val competingTxHashes: List<String> = emptyList(),
    val isOutcomeReported: Boolean = true,
) {

    val isAcceptedByRelayer: Boolean get() = txHash != null
}