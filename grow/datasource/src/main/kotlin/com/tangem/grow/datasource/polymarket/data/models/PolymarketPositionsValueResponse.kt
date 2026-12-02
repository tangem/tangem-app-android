package com.tangem.grow.datasource.polymarket.data.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketPositionsValueResponse(
    @Json(name = "data") val data: Data,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Data(
        @Json(name = "value") val value: SerializedBigDecimal,
    )
}