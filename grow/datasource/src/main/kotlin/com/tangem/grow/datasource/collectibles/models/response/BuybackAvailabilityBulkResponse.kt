package com.tangem.grow.datasource.collectibles.models.response

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One result per distinct NFT, in request order. */
@Serializable
data class BuybackAvailabilityBulkResponse(
    @SerialName("buybackAvailabilities")
    val results: List<Result>,
) {

    /**
     * @property isAvailable `null` when the backend could not check this NFT
     * @property amount the buyback price in USD cents
     * @property expiresAt ISO-8601 instant the offer ends at
     */
    @Serializable
    data class Result(
        @SerialName("nftAddress")
        val nftAddress: String,
        @SerialName("buybackAvailable")
        val isAvailable: Boolean? = null,
        @SerialName("buybackAmount")
        val amount: Long? = null,
        @SerialName("buybackExpiresAt")
        val expiresAt: String? = null,
    )
}