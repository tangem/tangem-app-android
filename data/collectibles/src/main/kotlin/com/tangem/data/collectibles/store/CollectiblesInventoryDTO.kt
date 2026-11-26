package com.tangem.data.collectibles.store

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class CollectiblesInventoryDTO(
    @SerialName("itemsByWallet")
    val itemsByWallet: Map<String, List<ItemDTO>> = emptyMap(),
) {

    @Serializable
    data class ItemDTO(
        @SerialName("asset")
        val asset: NFTAssetDto,
        @SerialName("buybackOffer")
        val buybackOffer: BuybackOfferDTO? = null,
    )

    /** The card as its on-chain metadata has it, so a change in how the attributes are read needs no new cache. */
    @Serializable
    data class NFTAssetDto(
        @SerialName("nftAddress")
        val nftAddress: String,
        @SerialName("name")
        val name: String? = null,
        @SerialName("description")
        val description: String? = null,
        @SerialName("imageUrl")
        val imageUrl: String? = null,
        @SerialName("traits")
        val traits: Map<String, String> = emptyMap(),
    )

    /**
     * @property amount the buyback price in whole USD, as a plain decimal string
     * @property expiresAt ISO-8601 instant the offer ends at
     */
    @Serializable
    data class BuybackOfferDTO(
        @SerialName("amount")
        val amount: String,
        @SerialName("expiresAt")
        val expiresAt: String? = null,
    )
}