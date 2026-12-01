package com.tangem.store.datasource.news.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class NewsCategoriesResponse(
    @Json(name = "items") val items: List<NewsCategoryDto>,
)