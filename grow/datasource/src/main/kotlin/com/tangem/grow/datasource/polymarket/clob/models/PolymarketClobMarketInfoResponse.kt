package com.tangem.grow.datasource.polymarket.clob.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class PolymarketClobMarketInfoResponse(
    @Json(name = "mts") val tickSize: String? = null,
    @Json(name = "fd") val fees: Fees? = null,
) {
    @JsonClass(generateAdapter = true)
    data class Fees(@Json(name = "r") val rate: String? = null, @Json(name = "e") val exponent: String? = null)
}