package com.tangem.grow.datasource.polymarket.clob.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketPriceRequest(
    @SerialName("token_id") @Json(name = "token_id") val tokenId: String,
    @Json(name = "side") val side: String,
)