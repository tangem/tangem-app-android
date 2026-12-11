package com.tangem.features.jointaccount.shortflow

import com.tangem.features.jointaccount.JointAccountFeatureToggles
import javax.inject.Inject

internal class DefaultJointAccountShortFlowAvailability @Inject constructor(
    private val featureToggles: JointAccountFeatureToggles,
) : JointAccountShortFlowAvailability {

    override val isAvailable: Boolean
        get() = featureToggles.isJointShortFlowEnabled
}