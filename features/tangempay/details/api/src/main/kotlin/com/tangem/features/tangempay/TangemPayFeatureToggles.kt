package com.tangem.features.tangempay

interface TangemPayFeatureToggles {
    val isGoogleWalletPushProvisioningEnabled: Boolean
    val isGoogleWalletButtonAlwaysShown: Boolean
    val isPlasticOrderFrameworkEnabled: Boolean
    val isBankDetailsScreenLoadingEnabled: Boolean
    val isReduceMainDependenciesEnabled: Boolean
    val isEurBankWithdrawEnabled: Boolean
    val isPlasticDeliveryDateEnabled: Boolean
}