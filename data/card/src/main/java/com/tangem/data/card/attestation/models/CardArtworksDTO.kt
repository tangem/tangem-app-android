package com.tangem.data.card.attestation.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class CardArtworksDTO(
    @SerialName("image_small_url") val imageSmallUrl: String?,
    @SerialName("image_small_signature") val imageSmallSignature: String?,
    @SerialName("image_large_url") val imageLargeUrl: String,
    @SerialName("image_large_signature") val imageLargeSignature: String,
)