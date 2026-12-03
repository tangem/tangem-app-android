package com.tangem.grow.datasource.collectibles.models.response.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The short form of a machine that the backend embeds in transactions and history events. */
@Serializable
data class MachineSummaryDTO(
    @SerialName("externalId")
    val externalId: String,
    @SerialName("name")
    val name: String,
    @SerialName("shortName")
    val shortName: String? = null,
)