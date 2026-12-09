package com.tangem.features.collectibles.impl.onboarding

import kotlinx.serialization.Serializable

@Serializable
internal sealed interface CollectiblesOnboardingBottomSheetConfig {

    @Serializable
    data class RegionRestricted(val countryCode: String?) : CollectiblesOnboardingBottomSheetConfig

    @Serializable
    data object WalletSelector : CollectiblesOnboardingBottomSheetConfig
}