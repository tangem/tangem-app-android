package com.tangem.features.moneyaccount

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import javax.inject.Inject

internal class DefaultMoneyAccountFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : MoneyAccountFeatureToggles {
    override val isMxnEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1778_MONEY_ACCOUNT_MXN_ENABLED)

    override val isYieldModeEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.TWI_1525_MONEY_ACCOUNT_YIELD_MODE_ENABLED,
        )

    override val isBankWithdrawFeeBreakdownEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_20000_BANK_WITHDRAW_FEE_BREAKDOWN_ENABLED,
        )

    override val isEurEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.AND_20274_MONEY_ACCOUNT_EUR_ENABLED)

    override val isBankDetailsScreenLoadingEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED,
        )
}