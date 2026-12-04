package com.tangem.store.datasource.news.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class NewsArticleDto(
    @Json(name = "id") val id: Int,
    @Json(name = "createdAt") val createdAt: String,
    @Json(name = "score") val score: Double,
    @Json(name = "language") val language: String,
    @Json(name = "isTrending") val isTrending: Boolean,
    @Json(name = "categories") val categories: List<NewsCategoryDto>,
    @Json(name = "relatedTokens") val relatedTokens: List<NewsRelatedTokenDto>,
    @Json(name = "title") val title: String,
    @Json(name = "newsUrl") val newsUrl: String,
)

@Serializable
@JsonClass(generateAdapter = true)
data class NewsCategoryDto(
    @Json(name = "id") val id: Int,
    @Json(name = "name") val name: String,
)

@Serializable
@JsonClass(generateAdapter = true)
data class NewsRelatedTokenDto(
    @Json(name = "id") val id: String,
    @Json(name = "symbol") val symbol: String,
    @Json(name = "name") val name: String,
)