package com.tangem.datasource.api.promotion.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/** Problem+json error body; [detail] carries request specifics such as the campaign id. */
@Serializable
@JsonClass(generateAdapter = true)
data class PromotionErrorResponse(
    @Json(name = "title") val title: String?,
    @Json(name = "detail") val detail: String?,
)