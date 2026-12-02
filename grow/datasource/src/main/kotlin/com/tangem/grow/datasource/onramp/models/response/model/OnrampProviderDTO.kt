package com.tangem.grow.datasource.onramp.models.response.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class OnrampProviderDTO(
    @Json(name = "providerId")
    val providerId: String,

    @Json(name = "paymentMethods")
    val paymentMethods: List<String>,
)