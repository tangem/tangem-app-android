package com.tangem.grow.datasource.collectibles.models.request

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** @property nftAddresses 1 to 100 mint addresses */
@Serializable
data class BuybackAvailabilityBulkRequestBody(
    @SerialName("nftAddresses")
    val nftAddresses: List<String>,
)