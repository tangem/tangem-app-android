package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class BindWalletsByReferralCodeBody(
    @Json(name = "walletIds") val walletIds: List<String>,
    @SerialName("referralCode") @Json(name = "referralCode") val refcode: String,
    @SerialName("utmCampaign") @Json(name = "utmCampaign") val campaign: String? = null,
)