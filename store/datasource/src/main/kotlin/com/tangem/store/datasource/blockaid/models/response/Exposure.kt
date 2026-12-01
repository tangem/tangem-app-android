package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class Exposure(
    @SerialName("asset_type") @Json(name = "asset_type") val assetType: String,
    @Json(name = "asset") val asset: Asset,
    @Json(name = "spenders") val spenders: Map<String, SpenderDetails>,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SpenderDetails(
    @Json(name = "exposure") val exposure: List<ExposureDetail>,
    @SerialName("is_approved_for_all") @Json(name = "is_approved_for_all") val isApprovedForAll: Boolean? = null,
    @Json(name = "approval") val approval: String? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class ExposureDetail(
    @Json(name = "value") val value: String? = null,
    @SerialName("raw_value") @Json(name = "raw_value") val rawValue: String? = null,
    @SerialName("token_id") @Json(name = "token_id") val tokenId: String? = null,
    @SerialName("logo_url") @Json(name = "logo_url") val logoUrl: String? = null,
)