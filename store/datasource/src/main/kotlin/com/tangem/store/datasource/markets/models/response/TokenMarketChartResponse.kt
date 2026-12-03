package com.tangem.store.datasource.markets.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class TokenMarketChartResponse(
    // There is a bug in the API, it returns null values.
    // We need to filter them out.
    @Json(name = "prices")
    val prices: Map<Long, SerializedBigDecimal?>,
)