package com.tangem.sdk.api.featuretoggles

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal class DefaultCardSdkFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : CardSdkFeatureToggles {

    override val isNewUserCodeFlowsEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1814_NEW_USER_CODE_FLOWS_ENABLED)

    override val isAccessCodeEdgeSpacesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20589_ACCESS_CODE_EDGE_SPACES_ENABLED)
}