package com.tangem.feature.rating.toggles

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal interface RatingFeatureToggles {

    /**
     * The swap details sheet offers a "Rate experience" button instead of the inline stars, and the rating
     * is no longer read from the survey vendor when the sheet opens
     */
    val isRateExperienceButtonEnabled: Boolean
}

internal class DefaultRatingFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : RatingFeatureToggles {

    override val isRateExperienceButtonEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1793_SWAP_IMPROVEMENTS_PHASE_5_ENABLED)
}