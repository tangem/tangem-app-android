package com.tangem.features.disclaimer.api.components

import com.tangem.core.navigation.FeatureEntry

data class DisclaimerEntry(
    val isTosAccepted: Boolean,
    val nextRoute: FeatureEntry? = null,
) : FeatureEntry