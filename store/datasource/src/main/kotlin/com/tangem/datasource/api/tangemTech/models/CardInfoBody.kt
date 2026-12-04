package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class CardInfoBody(
    @SerialName("card_id") @Json(name = "card_id") val cardId: String,
    @SerialName("card_public_key") @Json(name = "card_public_key") val cardPublicKey: String,
)