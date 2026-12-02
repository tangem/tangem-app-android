package com.tangem.grow.datasource.polymarket.clob.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketApiKeyResponse(
    @Json(name = "apiKey") val apiKey: String,
    @Json(name = "secret") val secret: String,
    @Json(name = "passphrase") val passphrase: String,
)