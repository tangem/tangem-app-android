package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.CollectiblesConst.CENTS_SCALE
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import com.tangem.utils.converter.Converter

/** A card as the gacha API describes it: a prize pool entry, or any NFT's metadata. */
internal class CollectiblesNftDtoConverter(
    private val imagesFactory: CollectibleImagesFactory,
) : Converter<CollectiblesNftDTO, CollectibleNft> {

    override fun convert(value: CollectiblesNftDTO): CollectibleNft = CollectibleNft(
        nftAddress = value.nftAddress,
        type = CollectibleNft.Type.CARD,
        name = null,
        description = null,
        cardName = value.cardName,
        serialNumber = value.serialNumber,
        year = value.year,
        set = null,
        grade = value.toGrade(),
        insuredValue = value.insuredValue?.movePointLeft(CENTS_SCALE),
        rarity = value.rarity?.toRarity(),
        images = imagesFactory.create(value.nftAddress),
    )

    private fun String.toRarity(): CollectibleRarity? =
        CollectibleRarity.entries.firstOrNull { it.name.equals(other = this, ignoreCase = true) }

    private fun CollectiblesNftDTO.toGrade(): CollectibleNft.Grade? {
        val company = gradingCompany?.takeIf(String::isNotBlank) ?: return null
        val value = gradeNum?.takeIf(String::isNotBlank) ?: return null

        return CollectibleNft.Grade(company = company, value = value, label = grade, id = gradingId, gemrate = null)
    }
}