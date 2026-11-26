package com.tangem.features.collectibles.impl.machinedetails.model.state

internal sealed interface CollectiblesBuyButtonState {

    data object Ready : CollectiblesBuyButtonState

    /** A pack can't be opened until the account is relinked, so the order screen is not reachable from here. */
    data object RelinkRequired : CollectiblesBuyButtonState
}