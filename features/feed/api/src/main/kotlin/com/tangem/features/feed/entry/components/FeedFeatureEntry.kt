package com.tangem.features.feed.entry.components

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PreselectedMarketsOrder
import com.tangem.domain.markets.PreselectedTokenDetailsSection
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.utils.annotations.RemoveWithToggle

sealed interface FeedFeatureEntry : FeatureEntry {

    data class MarketsTokenDetails(
        val token: TokenMarketParams,
        val appCurrency: AppCurrency,
        val shouldShowPortfolio: Boolean,
        val analyticsParams: AnalyticsParams? = null,
        val preselectedSection: PreselectedTokenDetailsSection? = null,
        val preselectedInterval: PreselectedMarketsInterval? = null,
        val shouldOpenExchanges: Boolean = false,
        val exchangesCount: Int? = null,
    ) : FeedFeatureEntry {
        data class AnalyticsParams(
            val blockchain: String?,
            val source: String,
        )
    }

    data class Markets(
        val preselectedOrder: PreselectedMarketsOrder? = null,
        val preselectedInterval: PreselectedMarketsInterval? = null,
    ) : FeedFeatureEntry

    /**
     * With [isTypeLocked] and a [preselectedEarnType], opens Earn for that type only (its intro, then its
     * assets) instead of the Earn feed with the type preselected. With [shouldContinueInFeed] the intro's Continue
     * closes the screen and opens the Earn tab of the feed hub on that type and all networks instead of the assets.
     */
    data class Earn(
        val preselectedEarnType: PreselectedEarnType? = null,
        val preselectedNetworkId: String? = null,
        val isTypeLocked: Boolean = false,
        @RemoveWithToggle(toggleName = "TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED", description = "Always true")
        val shouldContinueInFeed: Boolean = false,
        val source: AnalyticsParam.ScreensSources? = null,
    ) : FeedFeatureEntry
}