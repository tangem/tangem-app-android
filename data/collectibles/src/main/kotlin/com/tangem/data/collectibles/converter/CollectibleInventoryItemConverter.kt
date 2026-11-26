package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.BuybackOfferDTO
import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.ItemDTO
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.utils.converter.Converter
import java.time.Instant

internal class CollectibleInventoryItemConverter(
    private val nftConverter: CollectibleNftConverter,
) : Converter<ItemDTO, CollectibleInventoryItem> {

    override fun convert(value: ItemDTO): CollectibleInventoryItem {
        return CollectibleInventoryItem(
            nft = nftConverter.convert(value.asset),
            buybackOffer = value.buybackOffer?.toDomain(),
        )
    }

    /** A malformed offer is dropped instead of failing the read, which would end the store's flow for good. */
    private fun BuybackOfferDTO.toDomain(): CollectibleBuybackOffer? {
        return CollectibleBuybackOffer(
            amount = amount.toBigDecimalOrNull() ?: return null,
            expiresAt = expiresAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        )
    }
}