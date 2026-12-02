package com.tangem.grow.datasource.polymarket.clob.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketPriceHistoryResponse(
    @Json(name = "history") val history: List<Point>,
) {
    @Serializable
    @JsonClass(generateAdapter = true)
    data class Point(
        @SerialName("t") @Json(name = "t") val timestampSeconds: Long? = null,
        @SerialName("p") @Json(name = "p") val price: String? = null,
    )
}