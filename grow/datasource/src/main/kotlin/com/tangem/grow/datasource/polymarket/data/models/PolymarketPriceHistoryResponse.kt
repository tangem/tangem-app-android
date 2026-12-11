package com.tangem.grow.datasource.polymarket.data.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketPriceHistoryResponse(
    @SerialName("data") @Json(name = "data") val data: List<Point>? = null,
    @SerialName("pagination") @Json(name = "pagination") val pagination: Pagination? = null,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Point(
        @SerialName("timestamp") @Json(name = "timestamp") val timestampSeconds: Long? = null,
        @SerialName("price") @Json(name = "price") val price: String? = null,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Pagination(
        @SerialName("has_more") @Json(name = "has_more") val hasMore: Boolean = false,
    )
}