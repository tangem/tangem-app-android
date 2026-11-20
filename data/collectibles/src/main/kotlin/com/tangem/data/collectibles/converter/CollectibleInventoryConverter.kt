package com.tangem.data.collectibles.converter

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.StatusSource
import com.tangem.domain.nft.models.NFTCollection
import com.tangem.domain.nft.models.NFTCollections

internal object CollectibleInventoryConverter {

    /**
     * @param offers buybacks keyed by the NFT address
     * @return `null` while the cards are neither cached nor loaded
     */
    fun convert(
        collections: List<NFTCollections>,
        offers: Map<String, CollectibleBuybackOffer>,
    ): Either<CollectiblesError, List<CollectibleInventoryItem>>? {
        return when (val content = collections.firstOrNull()?.content) {
            is NFTCollections.Content.Error -> CollectiblesError.Api(content.error).left()
            is NFTCollections.Content.Collections -> {
                val loadedCollections = content.collections
                if (loadedCollections == null && content.source == StatusSource.CACHE) return null

                loadedCollections.orEmpty().flatMap { collection -> convertItems(collection, offers) }.right()
            }
            null -> emptyList<CollectibleInventoryItem>().right()
        }
    }

    private fun convertItems(
        collection: NFTCollection,
        offers: Map<String, CollectibleBuybackOffer>,
    ): List<CollectibleInventoryItem> {
        val assets = (collection.assets as? NFTCollection.Assets.Value)?.items.orEmpty()

        return assets.map { asset ->
            val nft = CollectibleNftConverter.convert(asset)
            CollectibleInventoryItem(nft = nft, buybackOffer = offers[nft.nftAddress])
        }
    }
}