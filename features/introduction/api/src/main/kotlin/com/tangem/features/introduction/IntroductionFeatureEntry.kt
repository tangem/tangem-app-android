package com.tangem.features.introduction

import com.tangem.common.routing.entity.InitScreenLaunchMode
import com.tangem.core.navigation.FeatureEntry

data class IntroductionFeatureEntry(
    val launchMode: InitScreenLaunchMode = InitScreenLaunchMode.Standard,
    val entryReason: EntryReason = EntryReason.Launch,
) : FeatureEntry {
    enum class EntryReason {
        Launch,
        LastWalletForgotten,
    }
}