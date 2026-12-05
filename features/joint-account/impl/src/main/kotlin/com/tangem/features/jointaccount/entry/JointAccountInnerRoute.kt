package com.tangem.features.jointaccount.entry

import com.tangem.core.navigation.FeatureEntry

// TODO: Remove once joint account hosts its inner screens in its own childStack instead of the root stack
internal sealed interface JointAccountInnerRoute : FeatureEntry {

    data class JointAccountJoin(
        val inviteId: String,
    ) : JointAccountInnerRoute
}