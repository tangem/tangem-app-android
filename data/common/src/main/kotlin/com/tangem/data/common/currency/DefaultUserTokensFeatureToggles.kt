package com.tangem.data.common.currency

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager

internal class DefaultUserTokensFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : UserTokensFeatureToggles {

    override val isUserTokensV2Enabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19990_USER_TOKENS_V2_ENABLED)
}