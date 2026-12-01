package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class AssetDiff(
    @SerialName("asset_type") @Json(name = "asset_type") val assetType: String,
    @Json(name = "asset") val asset: Asset,
    @SerialName("in") @Json(name = "in") val inTransfer: List<Transfer>? = null,
    @SerialName("out") @Json(name = "out") val outTransfer: List<Transfer>? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class Asset(
    @SerialName("chain_id") @Json(name = "chain_id") val chainId: Int? = null,
    @SerialName("logo_url") @Json(name = "logo_url") val logoUrl: String? = null,
    @Json(name = "symbol") val symbol: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "decimals") val decimals: Int? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class Transfer(
    @Json(name = "value") val value: String?,
    @SerialName("raw_value") @Json(name = "raw_value") val rawValue: String?,
)