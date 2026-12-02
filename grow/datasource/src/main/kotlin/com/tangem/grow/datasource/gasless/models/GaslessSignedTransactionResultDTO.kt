package com.tangem.grow.datasource.gasless.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/**
 * Result of gasless transaction signing.
 * Contains the signed transaction data and gas parameters.
 */
@Serializable
@JsonClass(generateAdapter = true)
data class GaslessSignedTransactionResultDTO(
    @Json(name = "txHash")
    val txHash: String,
)