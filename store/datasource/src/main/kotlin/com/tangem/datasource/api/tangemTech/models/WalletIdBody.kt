package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class WalletIdBody(
    @SerialName("id") @Json(name = "id") val walletId: String,
    @Json(name = "name") val name: String,
    @SerialName("type") @Json(name = "type") val walletType: WalletType? = null,
    @Json(name = "cards") val cards: List<CardInfoBody>? = null,
    @SerialName("ref") @Json(name = "ref") val refcode: String? = null,
    @Json(name = "campaign") val campaign: String? = null,
)