package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class Trace(
    @Json(name = "exposed") val exposed: Exposed?,
    @Json(name = "asset") val asset: NftAsset,
)

@Serializable
@JsonClass(generateAdapter = true)
data class Exposed(
    @SerialName("token_id") @Json(name = "token_id") val tokenId: String?,
    @SerialName("logo_url") @Json(name = "logo_url") val logoUrl: String?,
)

@Serializable
@JsonClass(generateAdapter = true)
data class NftAsset(
    @Json(name = "name") val name: String,
)