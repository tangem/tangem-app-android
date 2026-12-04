package com.tangem.features.tangempay

interface TangemPayFeatureToggles {
    val isGoogleWalletPushProvisioningEnabled: Boolean
    val isGoogleWalletButtonAlwaysShown: Boolean
    val isCardCloseReissueOrderFrameworkEnabled: Boolean
    val isPlasticOrderFrameworkEnabled: Boolean
    val isCardActionsEnabled: Boolean
    val isBankDetailsScreenLoadingEnabled: Boolean
    val isReduceMainDependenciesEnabled: Boolean
    val isCloseOnlyCardEnabled: Boolean
    val isPlasticOnItsWayEnabled: Boolean
}