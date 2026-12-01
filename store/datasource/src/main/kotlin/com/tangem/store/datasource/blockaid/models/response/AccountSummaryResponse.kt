package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class AccountSummaryResponse(
    @SerialName("assets_diffs") @Json(name = "assets_diffs") val assetsDiffs: List<AssetDiff>?,
    @Json(name = "exposures") val exposures: List<Exposure>?,
    @Json(name = "traces") val traces: List<Trace>?,
)