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

    override val isOrderFrameworkEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_15342_ORDER_FRAMEWORK_ENABLED)

    override val isCardCloseReissueOrderFrameworkEnabled: Boolean
        get() = isOrderFrameworkEnabled &&
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19790_ORDER_FRAMEWORK_CARD_CLOSE_REISSUE_ENABLED)

    override val isCardActionsEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19693_PAY_CARD_ACTIONS_ENABLED)

    override val isBankDetailsScreenLoadingEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED)

    override val isMainGroupEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1525_TANGEM_PAY_GROUP_ENABLED)

    override val isReduceMainDependenciesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19118_REDUCE_MAIN_DEPENDENCIES_ENABLED)

    override val isCloseOnlyCardEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19694_PAY_CLOSE_ONLY_CARD_ENABLED)

    override val isPlasticOnItsWayEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19696_PAY_PLASTIC_ON_ITS_WAY_ENABLED)
}