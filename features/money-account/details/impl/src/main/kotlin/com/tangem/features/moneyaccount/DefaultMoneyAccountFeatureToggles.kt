package com.tangem.features.moneyaccount

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import javax.inject.Inject

internal class DefaultMoneyAccountFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : MoneyAccountFeatureToggles {
    override val isEurEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.AND_20274_MONEY_ACCOUNT_EUR_ENABLED)

    override val isBankDetailsScreenLoadingEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED,
        )
}