package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.store.CollectiblesInventoryDTO.NFTAssetDto
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.utils.converter.Converter

/** Reads a Collector Crypt card from the attributes of its on-chain metadata. */
internal class CollectibleNftConverter(
    private val imagesFactory: CollectibleImagesFactory,
) : Converter<NFTAssetDto, CollectibleNft> {

    override fun convert(value: NFTAssetDto): CollectibleNft {
        val traits = value.traits

        return CollectibleNft(
            nftAddress = value.nftAddress,
            type = traits[TRAIT_TYPE].toType(),
            name = value.name,
            description = traits[TRAIT_DESCRIPTION] ?: value.description,
            cardName = traits[TRAIT_CARD_NAME],
            serialNumber = traits[TRAIT_SERIAL_NUMBER],
            year = traits[TRAIT_YEAR],
            set = traits[TRAIT_SET],
            grade = traits.toGrade(),
            insuredValue = traits[TRAIT_INSURED_VALUE]?.toBigDecimalOrNull(),
            rarity = null,
            images = imagesFactory.create(value.nftAddress),
        )
    }

    private fun String?.toType(): CollectibleNft.Type = when {
        equals(TYPE_CARD, ignoreCase = true) -> CollectibleNft.Type.CARD
        equals(TYPE_SEALED, ignoreCase = true) -> CollectibleNft.Type.SEALED
        else -> CollectibleNft.Type.UNKNOWN
    }

    private fun Map<String, String>.toGrade(): CollectibleNft.Grade? {
        val company = get(TRAIT_GRADING_COMPANY) ?: return null

        return CollectibleNft.Grade(
            company = company,
            value = get(TRAIT_GRADE_NUM),
            label = get(TRAIT_THE_GRADE),
            id = get(TRAIT_GRADING_ID),
            gemrate = get(TRAIT_GEMRATE_GRADE),
        )
    }

    private companion object {
        const val TRAIT_TYPE = "Type"
        const val TRAIT_CARD_NAME = "Card Name"
        const val TRAIT_DESCRIPTION = "Description"
        const val TRAIT_YEAR = "Year"
        const val TRAIT_SET = "Set"
        const val TRAIT_SERIAL_NUMBER = "Serial Number"
        const val TRAIT_INSURED_VALUE = "Insured Value"
        const val TRAIT_GRADING_COMPANY = "Grading Company"
        const val TRAIT_GRADE_NUM = "GradeNum"
        const val TRAIT_THE_GRADE = "The Grade"
        const val TRAIT_GRADING_ID = "Grading ID"
        const val TRAIT_GEMRATE_GRADE = "Gemrate Grade"

        const val TYPE_CARD = "Card"
        const val TYPE_SEALED = "Sealed"
    }
}