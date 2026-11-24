package com.tangem.domain.collectibles.models

/** @property buybackOffer `null` when the backend offers no buyback for the card */
data class CollectibleInventoryItem(
    val nft: CollectibleNft,
    val buybackOffer: CollectibleBuybackOffer?,
)

enum class CollectibleInventoryListType {
    WITH_BUYBACK,
    WITHOUT_BUYBACK,
}