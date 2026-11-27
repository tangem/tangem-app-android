package com.tangem.datasource.api.tangemTech.models.adoffer

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AdOfferErrorResponse(
    @Json(name = "code") val code: String? = null,
)