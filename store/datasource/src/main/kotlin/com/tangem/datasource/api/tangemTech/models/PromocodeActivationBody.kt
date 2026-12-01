package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PromocodeActivationBody(
    @Json(name = "promoCode") val promoCode: String,
    @Json(name = "address") val address: String,
    @Json(name = "walletId") val walletId: String,
    @Json(name = "paymentNetwork") val paymentNetwork: String? = null,
    @Json(name = "paymentCurrency") val paymentCurrency: String? = null,
)