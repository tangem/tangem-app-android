package com.tangem.features.welcome

import com.tangem.common.routing.entity.InitScreenLaunchMode
import com.tangem.core.navigation.FeatureEntry

data class WelcomeFeatureEntry(
    @Deprecated("No longer used, will be removed in future releases")
    val launchMode: InitScreenLaunchMode = InitScreenLaunchMode.Standard,
) : FeatureEntry