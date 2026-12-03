package com.tangem.data.tangempay.entity

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class BankWithdrawAttemptDM(
    @SerialName("id") val id: String,
    @SerialName("product_instance_id") val productInstanceId: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
    @SerialName("rail") val rail: String? = null,
    @SerialName("bank_account_id") val bankAccountId: String,
    @SerialName("is_recipient_saved") val isRecipientSaved: Boolean,
    @SerialName("deposit_address") val depositAddress: String,
    @SerialName("amount") val amount: String,
    @SerialName("fee") val fee: String,
    @SerialName("account_address") val accountAddress: String,
    @SerialName("executor_nonce") val executorNonce: String,
    @SerialName("eip712_hash") val eip712Hash: String,
    @SerialName("signed_at_millis") val signedAtMillis: Long = 0L,
    @SerialName("tx_hash") val txHash: String? = null,
    @SerialName("competing_tx_hashes") val competingTxHashes: List<String> = emptyList(),
    @SerialName("is_outcome_reported") val isOutcomeReported: Boolean = true,
)