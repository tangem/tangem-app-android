package com.tangem.features.collectibles.impl

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles

internal class DefaultCollectiblesFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : CollectiblesFeatureToggles {

    override val isCollectiblesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1640_COLLECTIBLES_PHASE_ONE_ENABLED)

    override val isBuybackBlockaidValidationEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            FeatureToggles.AND_20222_COLLECTIBLES_BUYBACK_BLOCKAID_VALIDATION_ENABLED,
        )

    override val isRecentOpeningsEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20314_COLLECTIBLES_RECENT_OPENINGS_ENABLED)
}