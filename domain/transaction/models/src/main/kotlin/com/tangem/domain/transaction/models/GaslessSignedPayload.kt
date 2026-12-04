package com.tangem.domain.transaction.models

data class GaslessSignedPayload(
    val payload: GaslessPayload,
    val signature: String,
    val userAddress: String,
    val chainId: Int,
    val eip7702Auth: Eip7702Authorization,
)