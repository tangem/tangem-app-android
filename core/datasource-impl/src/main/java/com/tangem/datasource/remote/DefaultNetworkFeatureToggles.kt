package com.tangem.datasource.remote

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import javax.inject.Inject

internal class DefaultNetworkFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : NetworkFeatureToggles {

    override val isKotlinxSerializationEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20241_KOTLINX_NETWORK_ENABLED)
}