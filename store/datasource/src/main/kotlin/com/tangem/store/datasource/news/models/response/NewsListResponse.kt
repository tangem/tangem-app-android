package com.tangem.store.datasource.news.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class NewsListResponse(
    @Json(name = "meta") val meta: NewsListMetaDto,
    @Json(name = "items") val items: List<NewsArticleDto>,
)

@Serializable
@JsonClass(generateAdapter = true)
data class NewsListMetaDto(
    @Json(name = "page") val page: Int,
    @Json(name = "limit") val limit: Int,
    @Json(name = "total") val total: Long,
    @Json(name = "hasNext") val hasNext: Boolean,
    @Json(name = "asOf") val asOf: String,
)