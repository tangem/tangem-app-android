package com.tangem.grow.datasource.yield.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class YieldMarketsResponse(
    @SerialName("tokens") @Json(name = "tokens") val marketDtos: List<YieldSupplyMarketTokenDto>,
    @SerialName("lastUpdatedAt") @Json(name = "lastUpdatedAt") val lastUpdated: String,
)