package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

// rates.keys = networkId's
@Serializable
@JsonClass(generateAdapter = true)
data class RatesResponse(
    @Json(name = "rates") val rates: Map<String, Double>,
)