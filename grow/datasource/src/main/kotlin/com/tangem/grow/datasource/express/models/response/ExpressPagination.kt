package com.tangem.grow.datasource.express.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ExpressPagination(
    @Json(name = "endCursor")
    val endCursor: String?,
    @Json(name = "startDeltaCursor")
    val startDeltaCursor: String?,
    @Json(name = "hasMore")
    val hasMore: Boolean,
)

@Serializable
@JsonClass(generateAdapter = true)
data class ExpressPaginationDelta(
    @Json(name = "startCursor")
    val startCursor: String?,
    @Json(name = "hasMore")
    val hasMore: Boolean,
)