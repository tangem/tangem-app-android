package com.tangem.features.feed

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager

internal class DefaultFeedFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : FeedFeatureToggles {

    override val isCategoryFiltersRedesignEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19514_CATEGORY_FILTERS_REDESIGN_ENABLED)

    override val isGetAndSwapPortfolioBlockEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            FeatureToggles.TWI_1975_MARKETS_CHARTS_CHANGE_BUTTON_ADD_FUNDS_ENABLED,
        )
}