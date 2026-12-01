package com.tangem.grow.datasource.gasless.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class GaslessSupportedTokens(
    @Json(name = "tokens") val tokens: List<GaslessTokenDTO>,
)