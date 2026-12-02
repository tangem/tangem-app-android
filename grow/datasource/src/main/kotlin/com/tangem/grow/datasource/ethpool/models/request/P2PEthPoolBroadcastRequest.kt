package com.tangem.grow.datasource.ethpool.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/**
 * Request body for broadcasting signed transaction
 *
 * Used in: POST /api/v1/staking/pool/{network}/transaction/send
 */
@Serializable
@JsonClass(generateAdapter = true)
data class P2PEthPoolBroadcastRequest(
    @Json(name = "signedTransaction")
    val signedTransaction: String,
)