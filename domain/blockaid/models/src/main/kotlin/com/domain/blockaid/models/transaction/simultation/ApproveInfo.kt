package com.domain.blockaid.models.transaction.simultation

import java.math.BigDecimal
import java.math.BigInteger

sealed class ApproveInfo {
    /**
     * @property approvedAmount requested allowance, null when BlockAid didn't report it
     */
    data class Amount(
        val approvedAmount: BigDecimal?,
        val isUnlimited: Boolean,
        val tokenInfo: TokenInfo,
        val spenderAddress: String,
    ) : ApproveInfo() {

        companion object {
            private const val UINT160_BITS = 160

            /** Permit2 caps allowances at uint160.max, so any allowance this large is effectively unlimited */
            val UNLIMITED_ALLOWANCE_THRESHOLD: BigInteger = BigInteger.ONE.shiftLeft(UINT160_BITS) - BigInteger.ONE
        }
    }

    data class NonFungibleToken(val name: String, val logoUrl: String?) : ApproveInfo()
}