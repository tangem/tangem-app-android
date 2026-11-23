package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.BuybackOfferDTO
import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.utils.converter.Converter

internal object BuybackOfferDTOConverter : Converter<CollectibleBuybackOffer, BuybackOfferDTO> {

    override fun convert(value: CollectibleBuybackOffer): BuybackOfferDTO {
        return BuybackOfferDTO(amount = value.amount.toPlainString(), expiresAt = value.expiresAt?.toString())
    }
}