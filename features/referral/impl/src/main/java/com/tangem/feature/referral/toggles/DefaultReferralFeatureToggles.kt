package com.tangem.feature.referral.toggles

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.feature.referral.api.ReferralFeatureToggles

internal class DefaultReferralFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : ReferralFeatureToggles {

    override val isMainButtonEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1991_MAIN_REFERRAL_BUTTON_ENABLED)
}