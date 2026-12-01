package com.tangem.grow.datasource.stakekit.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.stakekit.models.response.model.YieldDTO
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class EnabledYieldsResponse(
    @Json(name = "data")
    val data: List<YieldDTO>,
    @Json(name = "hasNextPage")
    val hasNextPage: Boolean,
    @Json(name = "limit")
    val limit: Int,
    @Json(name = "page")
    val page: Int,
)