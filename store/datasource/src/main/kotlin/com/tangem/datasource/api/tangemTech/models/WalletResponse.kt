package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
@Suppress("BooleanPropertyNaming")
data class WalletResponse(
    @RemoveWithToggle(
        toggleName = "AND_19990_USER_TOKENS_V2_ENABLED",
        description = "Only after the local flag is fed from notification preferences; goes with the startup sync",
    )
    @Json(name = "notifyStatus") val notifyStatus: Boolean? = null,
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String? = null,
)