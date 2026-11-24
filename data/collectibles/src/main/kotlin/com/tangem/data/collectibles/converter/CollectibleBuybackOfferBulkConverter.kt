package com.tangem.data.collectibles.converter

import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityBulkResponse
import com.tangem.grow.datasource.collectibles.models.response.BuybackAvailabilityResponse
import com.tangem.utils.converter.Converter

/** Buyback offers keyed by the NFT address; an NFT without an offer, or one the backend could not check, has none. */
internal object CollectibleBuybackOfferBulkConverter :
    Converter<List<BuybackAvailabilityBulkResponse.Result>, Map<String, CollectibleBuybackOffer>> {

    override fun convert(value: List<BuybackAvailabilityBulkResponse.Result>): Map<String, CollectibleBuybackOffer> {
        return value
            .mapNotNull { result ->
                val offer = CollectibleBuybackOfferConverter.convert(
                    BuybackAvailabilityResponse(
                        isAvailable = result.isAvailable == true,
                        amount = result.amount,
                        expiresAt = result.expiresAt,
                    ),
                )
                offer?.let { result.nftAddress to it }
            }
            .toMap()
    }
}