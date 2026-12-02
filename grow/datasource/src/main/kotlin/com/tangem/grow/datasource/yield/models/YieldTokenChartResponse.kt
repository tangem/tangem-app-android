package com.tangem.grow.datasource.yield.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class YieldTokenChartResponse(
    @Json(name = "underlying") val underlying: String,
    @Json(name = "market") val market: String,
    @Json(name = "bucketSizeDays") val bucketSizeDays: Int,
    @Json(name = "period") val period: String,
    @Json(name = "data") val data: List<DataPoint>,
    @SerialName("avr") @Json(name = "avr") val averageApy: SerializedBigDecimal,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class DataPoint(
        @Json(name = "bucketIndex") val bucketIndex: Int,
        @Json(name = "avgApy") val avgApy: SerializedBigDecimal,
        @Json(name = "start") val start: String? = null,
    )
}