package com.tangem.features.collectibles.impl.nftdetails

import kotlinx.serialization.Serializable

@Serializable
internal sealed interface CollectiblesNftDetailsBottomSheetConfig {

    @Serializable
    data object RegionRestricted : CollectiblesNftDetailsBottomSheetConfig
}