package com.tangem.feature.tokendetails.offramp.usdaccount

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal class DefaultUsdAccountSellFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : UsdAccountSellFeatureToggles {

    override val isUsdAccountSellEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1979_OFFRAMP_USD_ACCOUNT_ENABLED)
}