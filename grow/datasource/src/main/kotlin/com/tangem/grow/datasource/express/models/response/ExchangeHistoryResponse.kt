package com.tangem.grow.datasource.express.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ExchangeHistoryResponse(
    @Json(name = "items")
    val items: List<ExchangeItemResponse>,
    @Json(name = "pagination")
    val pagination: ExpressPagination,
)

@Serializable
@JsonClass(generateAdapter = true)
data class ExchangeHistoryDeltaResponse(
    @Json(name = "items")
    val items: List<ExchangeItemResponse>,
    @Json(name = "pagination")
    val pagination: ExpressPaginationDelta,
)