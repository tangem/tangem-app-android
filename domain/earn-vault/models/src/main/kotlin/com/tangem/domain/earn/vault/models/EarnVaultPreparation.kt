package com.tangem.domain.earn.vault.models

import java.math.BigDecimal
import java.math.BigInteger

enum class EarnVaultMode { INSTANT, QUEUED }

enum class EarnVaultStepType { WRAP, APPROVE, DEPOSIT, REDEEM, WITHDRAW, REQUEST_REDEEM, UNWRAP }

/** [data] is the calldata, at least the 4-byte selector; the backend's `value` is always 0, so it is not stored */
data class EarnVaultStep(
    val type: EarnVaultStepType,
    val to: String,
    val data: ByteArray,
    val gasLimit: BigInteger,
    val chainId: Long,
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EarnVaultStep) return false

        return type == other.type &&
            to == other.to &&
            data.contentEquals(other.data) &&
            gasLimit == other.gasLimit &&
            chainId == other.chainId
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + to.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + gasLimit.hashCode()
        result = 31 * result + chainId.hashCode()
        return result
    }
}

/** [steps] are ordered by the backend's index */
data class EarnVaultBatch(
    val batchId: String,
    val mode: EarnVaultMode,
    val steps: List<EarnVaultStep>,
)

/** [amountUnits] is [amount] in the token's minimal units, as the batch's calls carry it */
data class EarnVaultDepositPreparation(
    val batch: EarnVaultBatch,
    val amount: BigDecimal,
    val amountUnits: BigInteger,
)

/** [minAmountUnits] is [minAmount] in the token's minimal units, as the batch's calls carry it */
data class EarnVaultWithdrawPreparation(
    val batch: EarnVaultBatch,
    val expectedAmount: BigDecimal,
    val minAmount: BigDecimal,
    val minAmountUnits: BigInteger,
    val unwrapAmount: BigDecimal?,
)