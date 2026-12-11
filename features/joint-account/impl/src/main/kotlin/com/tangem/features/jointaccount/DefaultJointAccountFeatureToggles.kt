package com.tangem.features.jointaccount

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager

internal class DefaultJointAccountFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : JointAccountFeatureToggles {

    override val isJointAccountYieldModeEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.TWI_1785_JOINT_ACCOUNT_YIELD_MODE_ENABLED,
        )

    override val isJointShortFlowEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1934_JOINT_SHORT_FLOW_ENABLED)
}