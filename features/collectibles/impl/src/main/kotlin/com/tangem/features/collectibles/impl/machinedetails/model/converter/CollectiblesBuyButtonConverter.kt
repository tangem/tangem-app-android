package com.tangem.features.collectibles.impl.machinedetails.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.features.collectibles.impl.common.formatter.formatUsdc
import com.tangem.features.collectibles.impl.machinedetails.model.state.CollectiblesBuyButtonState
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM.BuyButtonUM
import com.tangem.utils.converter.Converter

internal class CollectiblesBuyButtonConverter(
    private val machine: CollectibleGachaMachine,
) : Converter<CollectiblesBuyButtonState, BuyButtonUM> {

    override fun convert(value: CollectiblesBuyButtonState): BuyButtonUM = when (value) {
        CollectiblesBuyButtonState.Ready -> BuyButtonUM(textRef = openText(), isEnabled = true, isLoading = false)
        CollectiblesBuyButtonState.RelinkRequired -> BuyButtonUM(
            textRef = resourceReference(R.string.collectibles_machine_relink_button),
            isEnabled = false,
            isLoading = false,
        )
    }

    private fun openText(): TextReference = resourceReference(
        id = R.string.collectibles_machine_open_button,
        formatArgs = wrappedList(machine.price.formatUsdc(minDecimals = 0)),
    )
}