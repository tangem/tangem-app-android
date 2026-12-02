package com.tangem.grow.datasource.polymarket.clob.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketClobMarketInfoResponse(
    @SerialName("mts") @Json(name = "mts") val tickSize: String? = null,
    @SerialName("fd") @Json(name = "fd") val fees: Fees? = null,
) {
    @Serializable
    @JsonClass(generateAdapter = true)
    data class Fees(
        @SerialName("r") @Json(name = "r") val rate: String? = null,
        @SerialName("e") @Json(name = "e") val exponent: String? = null,
    )
}