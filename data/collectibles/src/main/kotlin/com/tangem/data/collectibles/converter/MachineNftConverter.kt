package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.CollectiblesConst.CENTS_SCALE
import com.tangem.domain.collectibles.models.CollectibleGachaMachineNft
import com.tangem.domain.collectibles.models.CollectibleRarity
import com.tangem.grow.datasource.collectibles.models.response.model.MachineNftDTO
import com.tangem.utils.converter.Converter

internal object MachineNftConverter : Converter<MachineNftDTO, CollectibleGachaMachineNft> {

    override fun convert(value: MachineNftDTO): CollectibleGachaMachineNft = CollectibleGachaMachineNft(
        nftAddress = value.nftAddress,
        year = value.year,
        serialNumber = value.serialNumber,
        cardName = value.cardName,
        rarity = value.rarity?.toRarity(),
        grade = value.toGrade(),
        frontImageUrl = value.imageFront,
        backImageUrl = value.imageBack,
        insuredValue = value.insuredValue?.movePointLeft(CENTS_SCALE),
    )

    private fun String.toRarity(): CollectibleRarity? =
        CollectibleRarity.entries.firstOrNull { it.name.equals(other = this, ignoreCase = true) }

    private fun MachineNftDTO.toGrade(): CollectibleGachaMachineNft.Grade? {
        val company = gradingCompany?.takeIf(String::isNotBlank) ?: return null
        val grade = gradeNum?.takeIf(String::isNotBlank) ?: return null

        return CollectibleGachaMachineNft.Grade(company = company, value = grade)
    }
}