package com.tangem.features.earn.impl

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.features.earn.api.EarnFeatureToggles

internal class DefaultEarnFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : EarnFeatureToggles {

    override val isGauntletVaultEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1869_GAUNTLET_VAULT_ENABLED)

    override val isProductHeroVideosEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20504_EARN_PRODUCT_HERO_VIDEOS_ENABLED)
}