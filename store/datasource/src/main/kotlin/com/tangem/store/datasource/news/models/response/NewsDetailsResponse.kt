package com.tangem.store.datasource.news.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class NewsDetailsResponse(
    @Json(name = "id") val id: Int,
    @Json(name = "createdAt") val createdAt: String,
    @Json(name = "score") val score: Double,
    @Json(name = "language") val language: String,
    @Json(name = "isTrending") val isTrending: Boolean,
    @Json(name = "categories") val categories: List<NewsCategoryDto>,
    @Json(name = "relatedTokens") val relatedTokens: List<NewsRelatedTokenDto>,
    @Json(name = "title") val title: String,
    @Json(name = "newsUrl") val newsUrl: String,
    @Json(name = "shortContent") val shortContent: String,
    @Json(name = "content") val content: String,
    @Json(name = "relatedArticles") val relatedArticles: List<NewsRelatedArticleDto>,
)

@Serializable
@JsonClass(generateAdapter = true)
data class NewsRelatedArticleDto(
    @Json(name = "id") val id: Int,
    @Json(name = "title") val title: String,
    @Json(name = "media") val media: Media,
    @Json(name = "language") val language: String,
    @Json(name = "publishedAt") val publishedAt: String,
    @Json(name = "url") val url: String,
    @Json(name = "imageUrl") val imageUrl: String? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class Media(
    @Json(name = "id") val id: Int,
    @Json(name = "name") val name: String,
)