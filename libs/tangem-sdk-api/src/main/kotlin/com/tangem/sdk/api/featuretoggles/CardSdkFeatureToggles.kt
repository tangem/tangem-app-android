package com.tangem.sdk.api.featuretoggles

/**
 * Card SDK feature toggles
 *
[REDACTED_AUTHOR]
 */
interface CardSdkFeatureToggles {

    val isNewUserCodeFlowsEnabled: Boolean

    /** Once enabled, must never be disabled: access codes set with edge spaces could not be entered anymore. */
    val isAccessCodeEdgeSpacesEnabled: Boolean
}