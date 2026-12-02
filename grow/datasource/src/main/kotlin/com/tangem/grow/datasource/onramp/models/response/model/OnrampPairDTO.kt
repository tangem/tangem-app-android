package com.tangem.grow.datasource.onramp.models.response.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.onramp.models.common.OnrampDestinationDTO
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class OnrampPairDTO(
    @Json(name = "fromCurrencyCode")
    val fromCurrencyCode: String?,

    @Json(name = "to")
    val to: OnrampDestinationDTO,

    @Json(name = "providers")
    val providers: List<OnrampProviderDTO>,
)