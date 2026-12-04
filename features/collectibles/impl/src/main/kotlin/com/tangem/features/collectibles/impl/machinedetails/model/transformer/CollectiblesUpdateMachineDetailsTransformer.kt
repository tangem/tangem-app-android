package com.tangem.features.collectibles.impl.machinedetails.model.transformer

import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.features.collectibles.impl.common.formatter.formatUsd
import com.tangem.features.collectibles.impl.machinedetails.model.converter.CollectiblesBuyButtonConverter
import com.tangem.features.collectibles.impl.machinedetails.model.converter.CollectiblesMachineDetailRowsConverter
import com.tangem.features.collectibles.impl.machinedetails.model.converter.CollectiblesMachineTiersConverter
import com.tangem.features.collectibles.impl.machinedetails.model.state.CollectiblesBuyButtonState
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.utils.transformer.Transformer

internal class CollectiblesUpdateMachineDetailsTransformer(
    val machine: CollectibleGachaMachine,
    val onCloseClick: () -> Unit,
    val onBuyClick: () -> Unit,
    val onTurboCheckedChange: (Boolean) -> Unit,
    val onTurboInfoClick: () -> Unit,
) : Transformer<CollectiblesMachineDetailsUM> {
    override fun transform(prevState: CollectiblesMachineDetailsUM): CollectiblesMachineDetailsUM {
        val previousContent = prevState as? CollectiblesMachineDetailsUM.Content

        return CollectiblesMachineDetailsUM.Content(
            onCloseClick = onCloseClick,
            title = stringReference(machine.shortName.ifBlank { machine.name }),
            imageUrl = machine.imageUrl,
            tiers = CollectiblesMachineTiersConverter.convert(machine),
            details = CollectiblesMachineDetailRowsConverter.convert(machine),
            prizePool = previousContent?.prizePool ?: CollectiblesMachineDetailsUM.PrizePoolUM.Loading,
            footer = CollectiblesMachineDetailsUM.FooterUM(
                isTurboEnabled = previousContent?.footer?.isTurboEnabled == true,
                onTurboCheckedChange = onTurboCheckedChange,
                onTurboInfoClick = onTurboInfoClick,
                expectedValue = stringReference(machine.expectedValue.formatUsd()),
                buyButton = CollectiblesBuyButtonConverter(machine).convert(CollectiblesBuyButtonState.Ready),
                onBuyClick = onBuyClick,
            ),
            recentOpenings = previousContent?.recentOpenings ?: CollectiblesMachineDetailsUM.RecentOpeningsUM.Hidden,
        )
    }
}