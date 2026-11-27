package com.tangem.features.collectibles.impl.machinedetails.model.converter

import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.collectibles.models.CollectibleNft
import com.tangem.features.collectibles.impl.common.formatter.CollectibleCardNameFormatter
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.utils.converter.Converter

/** @property onPrizeClick opens the collectible's details by its mint address */
internal class CollectiblesPrizeConverter(
    private val onPrizeClick: (nftAddress: String) -> Unit,
) : Converter<CollectibleNft, CollectiblesMachineDetailsUM.PrizeUM> {

    override fun convert(value: CollectibleNft): CollectiblesMachineDetailsUM.PrizeUM {
        return CollectiblesMachineDetailsUM.PrizeUM(
            id = value.nftAddress,
            imageUrl = value.images.thumbnail,
            grade = value.grade?.let { stringReference("${it.company}${it.value.orEmpty()}") },
            title = stringReference(
                CollectibleCardNameFormatter.title(
                    year = value.year,
                    serialNumber = value.serialNumber,
                    cardName = value.cardName,
                ),
            ),
            value = stringReference(value.insuredValue.formatUsd()),
            onClick = { onPrizeClick(value.nftAddress) },
        )
    }
}