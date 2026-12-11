package com.tangem.features.jointaccount

/**
 * Feature toggles of the joint account feature.
 */
interface JointAccountFeatureToggles {

    val isJointAccountYieldModeEnabled: Boolean

    val isJointShortFlowEnabled: Boolean
}