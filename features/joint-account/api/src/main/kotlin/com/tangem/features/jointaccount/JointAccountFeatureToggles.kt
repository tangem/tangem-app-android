package com.tangem.features.jointaccount

/**
 * Feature toggles of the joint account feature.
 */
interface JointAccountFeatureToggles {

    val isJointAccountEnabled: Boolean

    val isJointAccountYieldModeEnabled: Boolean
}