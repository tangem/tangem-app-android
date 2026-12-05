package com.tangem.features.collectibles.impl.nftdetails

import kotlinx.serialization.Serializable

@Serializable
internal sealed interface CollectiblesNftDetailsBottomSheetConfig {

    @Serializable
    data class RegionRestricted(val countryCode: String?) : CollectiblesNftDetailsBottomSheetConfig

    @Serializable
    data object PhysicalDeliveryComingSoon : CollectiblesNftDetailsBottomSheetConfig
}