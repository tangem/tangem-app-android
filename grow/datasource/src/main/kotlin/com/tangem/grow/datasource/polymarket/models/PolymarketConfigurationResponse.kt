package com.tangem.grow.datasource.polymarket.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketConfigurationResponse(
    @Json(name = "builderCode") val builderCode: String,
    @Json(name = "chainlinkApiKey") val chainlinkApiKey: String? = null,
)