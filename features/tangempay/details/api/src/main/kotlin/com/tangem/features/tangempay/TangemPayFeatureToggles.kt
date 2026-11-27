package com.tangem.features.tangempay

interface TangemPayFeatureToggles {
    val isGoogleWalletPushProvisioningEnabled: Boolean
    val isGoogleWalletButtonAlwaysShown: Boolean
    val isOrderFrameworkEnabled: Boolean
    val isCardCloseReissueOrderFrameworkEnabled: Boolean
    val isCardActionsEnabled: Boolean
    val isBankDetailsScreenLoadingEnabled: Boolean
    val isMainGroupEnabled: Boolean
    val isReduceMainDependenciesEnabled: Boolean
    val isCloseOnlyCardEnabled: Boolean
    val isPlasticOnItsWayEnabled: Boolean
}