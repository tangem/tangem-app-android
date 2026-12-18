package com.tangem.features.jointaccount.creation.model

import com.tangem.features.jointaccount.JointAccountFeatureEntry

/** What the flow container hands to every step: the flow input plus the shared draft */
internal data class JointAccountCreationChildParams(
    val source: JointAccountFeatureEntry.JointAccountCreation.Source,
    val isShortFlow: Boolean = false,
    val draftHolder: JointAccountCreationDraftHolder,
)