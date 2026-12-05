package com.tangem.features.onramp.entry

import com.tangem.core.navigation.FeatureEntry

/** Onramp screens that are still pushed to the root stack, as the feature has no stack of its own yet. */
internal sealed interface OnrampInnerRoute : FeatureEntry {

    data class Success(val txId: String) : OnrampInnerRoute
}