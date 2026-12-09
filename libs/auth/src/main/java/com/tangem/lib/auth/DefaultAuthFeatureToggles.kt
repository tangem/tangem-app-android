package com.tangem.lib.auth

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager

internal class DefaultAuthFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : AuthFeatureToggles {

    override val isServerTimeEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20365_DPOP_SERVER_TIME_ENABLED)
}