package com.tangem.grow.datasource.ethpool.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

/**
 * Unsigned transaction structure
 *
 * Used in deposit, withdraw responses
 */
@Serializable
@JsonClass(generateAdapter = true)
data class P2PEthPoolUnsignedTxDTO(
    @Json(name = "serializeTx")
    val serializeTx: String,
    @Json(name = "to")
    val to: String,
    @Json(name = "data")
    val data: String,
    @Json(name = "value")
    val value: String,
    @Json(name = "nonce")
    val nonce: Int,
    @Json(name = "chainId")
    val chainId: Int,
    @Json(name = "gasLimit")
    val gasLimit: SerializedBigDecimal,
    @Json(name = "maxFeePerGas")
    val maxFeePerGas: SerializedBigDecimal,
    @Json(name = "maxPriorityFeePerGas")
    val maxPriorityFeePerGas: SerializedBigDecimal,
)