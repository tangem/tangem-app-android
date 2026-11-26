package com.tangem.domain.earn.vault.models

import java.math.BigInteger

data class EarnVaultRegistration(
    val marketId: EarnVaultMarketId,
    val address: String,
    val batchId: String,
    val transactions: List<EarnVaultSignedStep>,
)

data class EarnVaultSignedStep(
    val type: EarnVaultStepType,
    val txHash: String,
    val rawTransaction: String,
    val nonce: BigInteger,
)

sealed interface EarnVaultSendResult {

    data object Sent : EarnVaultSendResult

    data class Failed(val error: String) : EarnVaultSendResult
}