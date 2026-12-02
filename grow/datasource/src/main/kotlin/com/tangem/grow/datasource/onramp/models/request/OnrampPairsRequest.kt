package com.tangem.grow.datasource.onramp.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.onramp.models.common.OnrampDestinationDTO
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class OnrampPairsRequest(
    @Json(name = "fromCurrencyCode")
    val fromCurrencyCode: String?,

    @Json(name = "countryCode")
    val countryCode: String,

    @Json(name = "to")
    val to: List<OnrampDestinationDTO>,
)