package com.tangem.datasource.api.tangemTech.models.adoffer

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class AdOfferResponse(
    @Json(name = "key") val key: String,
    @Json(name = "imageUrl") val imageUrl: String,
    @Json(name = "title") val title: String,
    @Json(name = "subtitle") val subtitle: String,
    @Json(name = "disclaimer") val disclaimer: String?,
)