package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.CollectiblesConst.CENTS_SCALE
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.domain.collectibles.models.OpenedCollectiblePack
import com.tangem.grow.datasource.collectibles.models.response.CollectibleTxResponse
import com.tangem.utils.converter.Converter

internal class OpenedPackConverter(
    private val imagesFactory: CollectibleImagesFactory,
) : Converter<OpenedPackConverter.Input, OpenedCollectiblePack> {

    override fun convert(value: Input): OpenedCollectiblePack = with(value.nft) {
        OpenedCollectiblePack(
            txId = value.txId,
            nftAddress = nftAddress,
            images = imagesFactory.create(nftAddress),
            rarity = CollectibleRarity.entries.firstOrNull { it.name.equals(other = rarity, ignoreCase = true) },
            gradingCompany = gradingCompany,
            gradeNum = gradeNum,
            gradingId = gradingId,
            year = year,
            cardName = cardName,
            serialNumber = serialNumber,
            insuredValue = insuredValue?.movePointLeft(CENTS_SCALE),
        )
    }

    data class Input(val txId: String, val nft: CollectibleTxResponse.NftWonDTO)
}