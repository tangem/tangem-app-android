package com.tangem.domain.transaction.models

import java.math.BigInteger

data class GaslessSignedMessage(
    val executorNonce: BigInteger,
    val eip712Hash: String,
    val sourceAddress: String,
)