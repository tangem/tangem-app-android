package com.tangem.data.collectibles.converter

import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.domain.collectibles.utils.createCollectibleNftTitle
import com.tangem.domain.nft.models.NFTAsset
import com.tangem.utils.converter.Converter

/** Reads a Collector Crypt card from the attributes of its on-chain metadata. */
internal object CollectibleNftConverter : Converter<NFTAsset, CollectibleNft> {

    private const val TRAIT_TYPE = "Type"
    private const val TRAIT_CARD_NAME = "Card Name"
    private const val TRAIT_DESCRIPTION = "Description"
    private const val TRAIT_YEAR = "Year"
    private const val TRAIT_SET = "Set"
    private const val TRAIT_SERIAL_NUMBER = "Serial Number"
    private const val TRAIT_INSURED_VALUE = "Insured Value"
    private const val TRAIT_GRADING_COMPANY = "Grading Company"
    private const val TRAIT_GRADE_NUM = "GradeNum"
    private const val TRAIT_THE_GRADE = "The Grade"
    private const val TRAIT_GRADING_ID = "Grading ID"
    private const val TRAIT_GEMRATE_GRADE = "Gemrate Grade"

    private const val TYPE_CARD = "Card"
    private const val TYPE_SEALED = "Sealed"

    private val NFTAsset.nftAddress: String
        get() = when (val id = id) {
            is NFTAsset.Identifier.Solana -> id.tokenAddress
            else -> id.stringValue
        }

    override fun convert(value: NFTAsset): CollectibleNft {
        val traits = value.traits
            .filter { it.value.isNotBlank() }
            .associate { it.name to it.value }

        val cardName = traits[TRAIT_CARD_NAME]
        val year = traits[TRAIT_YEAR]

        return CollectibleNft(
            nftAddress = value.nftAddress,
            type = traits[TRAIT_TYPE].toType(),
            title = createCollectibleNftTitle(
                year = year,
                serialNumber = traits[TRAIT_SERIAL_NUMBER],
                cardName = cardName,
            ),
            name = value.name,
            description = traits[TRAIT_DESCRIPTION] ?: value.description,
            cardName = cardName,
            year = year,
            set = traits[TRAIT_SET],
            grade = traits.toGrade(),
            insuredValue = traits[TRAIT_INSURED_VALUE]?.toBigDecimalOrNull(),
            rarity = null,
            frontImageUrl = value.media?.imageUrl,
            backImageUrl = null,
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
}