package com.tangem.grow.datasource.polymarket.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/**
 * Response of `GET /api/predictions/v1/categories` (BFF `CategoriesResponse`).
 */
@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketCategoriesResponse(
    @Json(name = "categories") val categories: List<PolymarketCategoryDto>,
)

/** BFF `Category`. */
@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketCategoryDto(
    @Json(name = "id") val id: Int,
    @Json(name = "label") val label: String,
    @Json(name = "icon") val icon: String?,
    @Json(name = "subcategories") val subcategories: List<PolymarketCategoryDto>? = null,
    @Json(name = "filters") val filters: List<String>? = null,
)