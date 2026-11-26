package com.tangem.features.managetokens.featuretoggles

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal class DefaultManageTokensFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : ManageTokensFeatureToggles {

    override val isNetworksRankingRedesignEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED)
}