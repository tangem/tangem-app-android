package com.tangem.domain.earn.vault.models

import com.tangem.domain.transaction.models.GaslessSignedPayload
import java.math.BigInteger

sealed interface EarnVaultRegistration {

    val marketId: EarnVaultMarketId
    val address: String
    val batchId: String

    data class Signed(
        override val marketId: EarnVaultMarketId,
        override val address: String,
        override val batchId: String,
        val transactions: List<EarnVaultSignedStep>,
    ) : EarnVaultRegistration

    data class Gasless(
        override val marketId: EarnVaultMarketId,
        override val address: String,
        override val batchId: String,
        val payload: GaslessSignedPayload,
    ) : EarnVaultRegistration
}

data class EarnVaultSignedStep(
    val type: EarnVaultStepType,
    val txHash: String,
    val rawTransaction: String,
    val nonce: BigInteger,
)

sealed interface EarnVaultSendResult {

    /** @property txHash the hash the gasless service returned for a batch reported by its id */
    data class Sent(val txHash: String? = null) : EarnVaultSendResult

    data class Failed(val error: String) : EarnVaultSendResult
}