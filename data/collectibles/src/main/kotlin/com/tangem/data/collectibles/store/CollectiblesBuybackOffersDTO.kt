package com.tangem.data.collectibles.store

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class CollectiblesBuybackOffersDTO(
    @SerialName("offersByWallet")
    val offersByWallet: Map<String, List<BuybackOfferDTO>> = emptyMap(),
) {

    /**
     * @property amount the buyback price in whole USD, as a plain decimal string
     * @property expiresAt ISO-8601 instant the offer ends at
     */
    @Serializable
    data class BuybackOfferDTO(
        @SerialName("nftAddress")
        val nftAddress: String,
        @SerialName("amount")
        val amount: String,
        @SerialName("expiresAt")
        val expiresAt: String? = null,
    )
}