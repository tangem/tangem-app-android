package com.tangem.data.card.attestation.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
internal data class CardVerificationInfoDTO(
    @Json(name = "manufacturer_signature") val manufacturerSignature: String?,
    @Json(name = "issuer_signature") val issuerSignature: String?,
)