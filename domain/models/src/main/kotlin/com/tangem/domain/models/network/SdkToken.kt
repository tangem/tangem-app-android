package com.tangem.domain.models.network

import kotlinx.serialization.Serializable

/**
 * Domain mirror of the blockchain SDK `Token`: a token as an explorer or the SDK describes it, with no network and no
 * wallet context.
 *
 * @property name            full name of the token
 * @property symbol          display symbol of the token (e.g. `USDT`)
 * @property contractAddress token contract address
 * @property decimals        number of decimals of the token
 */
@Serializable
data class SdkToken(
    val name: String,
    val symbol: String,
    val contractAddress: String,
    val decimals: Int,
)