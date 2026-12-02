package com.tangem.grow.datasource.express.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class AssetsRequestBody(
    @Json(name = "tokensList") val tokensList: List<LeastTokenInfo>?,
)