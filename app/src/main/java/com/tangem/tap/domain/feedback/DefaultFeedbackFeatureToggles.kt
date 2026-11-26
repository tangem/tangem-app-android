package com.tangem.tap.domain.feedback

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.feedback.FeedbackFeatureToggles

internal class DefaultFeedbackFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : FeedbackFeatureToggles {

    override val isPaySupportRoutingEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.AND_19695_PAY_SUPPORT_ROUTING_ENABLED)

    override val isPaySupportAddressChipEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_19703_PAY_SUPPORT_ADDRESS_CHIP_ENABLED,
        )
}