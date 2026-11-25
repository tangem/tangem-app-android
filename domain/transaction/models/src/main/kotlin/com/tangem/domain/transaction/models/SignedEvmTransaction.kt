package com.tangem.domain.transaction.models

import java.math.BigInteger

/**
 * @property rawTransaction `0x`-prefixed hex, ready to be broadcast
 * @property txHash `0x`-prefixed keccak-256 of [rawTransaction]
 */
data class SignedEvmTransaction(
    val rawTransaction: String,
    val txHash: String,
    val nonce: BigInteger,
)