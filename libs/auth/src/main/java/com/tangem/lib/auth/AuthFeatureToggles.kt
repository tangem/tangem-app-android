package com.tangem.lib.auth

internal interface AuthFeatureToggles {

    /** DPoP proofs and token lifetimes follow the backend's clock instead of the device's */
    val isServerTimeEnabled: Boolean
}