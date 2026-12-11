package com.tangem.features.tangempay

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.utils.annotations.RemoveWithToggle

internal class DefaultTangemPayFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : TangemPayFeatureToggles {
    override val isGoogleWalletPushProvisioningEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1062_GOOGLE_WALLET_PUSH_PROVISIONING_ENABLED)

    @RemoveWithToggle(
        toggleName = "TWI_1062_GOOGLE_WALLET_PUSH_PROVISIONING_ENABLED",
        description = "debug switch, drop TWI_1062_GOOGLE_WALLET_BUTTON_ALWAYS_SHOWN with the interface property",
    )
    override val isGoogleWalletButtonAlwaysShown: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1062_GOOGLE_WALLET_BUTTON_ALWAYS_SHOWN)

    override val isPlasticOrderFrameworkEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED)

    override val isBankDetailsScreenLoadingEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED)

    override val isReduceMainDependenciesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19118_REDUCE_MAIN_DEPENDENCIES_ENABLED)

    override val isEurBankWithdrawEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20276_EUR_BANK_WITHDRAW_ENABLED)

    override val isPlasticDeliveryDateEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20269_PAY_PLASTIC_DELIVERY_DATE_ENABLED)
}