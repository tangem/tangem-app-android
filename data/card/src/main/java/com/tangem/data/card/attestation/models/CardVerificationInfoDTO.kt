package com.tangem.data.card.attestation.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class CardVerificationInfoDTO(
    @SerialName("manufacturer_signature") val manufacturerSignature: String?,
    @SerialName("issuer_signature") val issuerSignature: String?,
)