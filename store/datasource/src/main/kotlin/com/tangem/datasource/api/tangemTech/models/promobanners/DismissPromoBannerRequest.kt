package com.tangem.datasource.api.tangemTech.models.promobanners

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class DismissPromoBannerRequest(
    @Json(name = "walletId") val walletId: String,
    @Json(name = "status") val status: BannerDisplayStatus,
) {

    @Serializable
    @JsonClass(generateAdapter = false)
    enum class BannerDisplayStatus {
        @SerialName("active") @Json(name = "active") ACTIVE,

        @SerialName("dismissed") @Json(name = "dismissed") DISMISSED,
    }
}