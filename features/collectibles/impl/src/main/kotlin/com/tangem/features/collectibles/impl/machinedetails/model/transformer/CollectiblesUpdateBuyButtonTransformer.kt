package com.tangem.features.collectibles.impl.machinedetails.model.transformer

import com.tangem.domain.collectibles.models.CollectibleGachaMachine
import com.tangem.features.collectibles.impl.machinedetails.model.converter.CollectiblesBuyButtonConverter
import com.tangem.features.collectibles.impl.machinedetails.model.state.CollectiblesBuyButtonState
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM
import com.tangem.utils.transformer.Transformer

/**
 * The account status decides the button through [CollectiblesBuyButtonConverter]; the region check that a tap
 * starts only spins the button it finds, so finishing the check can't overwrite a relink that arrived meanwhile.
 */
internal class CollectiblesUpdateBuyButtonTransformer(
    private val update: Update,
) : Transformer<CollectiblesMachineDetailsUM> {

    override fun transform(prevState: CollectiblesMachineDetailsUM): CollectiblesMachineDetailsUM {
        if (prevState !is CollectiblesMachineDetailsUM.Content) return prevState

        val prevButton = prevState.footer.buyButton
        val buyButton = when (update) {
            is Update.Status -> CollectiblesBuyButtonConverter(update.machine).convert(update.state)
            is Update.Loading -> prevButton.copy(isLoading = update.isLoading)
        }

        return prevState.copy(footer = prevState.footer.copy(buyButton = buyButton))
    }

    sealed interface Update {

        data class Status(val machine: CollectibleGachaMachine, val state: CollectiblesBuyButtonState) : Update

        data class Loading(val isLoading: Boolean) : Update
    }
}