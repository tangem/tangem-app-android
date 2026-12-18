package com.tangem.features.tangempay

interface TangemPayFeatureToggles {
    val isGoogleWalletPushProvisioningEnabled: Boolean
    val isGoogleWalletButtonAlwaysShown: Boolean
    val isBankDetailsScreenLoadingEnabled: Boolean
    val isEurBankWithdrawEnabled: Boolean
    val isPlasticDeliveryDateEnabled: Boolean
}