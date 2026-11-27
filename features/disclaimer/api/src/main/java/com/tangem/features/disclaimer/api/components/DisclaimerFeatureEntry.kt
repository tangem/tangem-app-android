package com.tangem.features.disclaimer.api.components

import com.tangem.core.navigation.FeatureEntry

data class DisclaimerFeatureEntry(
    val isTosAccepted: Boolean,
    val nextRoute: FeatureEntry? = null,
) : FeatureEntry