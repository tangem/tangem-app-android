package com.tangem.features.feed.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import com.tangem.features.feed.entry.components.FeedEntryComponent
import com.tangem.features.feed.entry.components.FeedEntryRoute
import javax.inject.Inject

internal class DefaultFeedComponentFactory @Inject constructor(
    private val earnTypeComponentFactory: EarnTypeComponent.Factory,
    private val feedEntryComponentFactory: FeedEntryComponent.Factory,
) : FeatureComponentFactory<FeedFeatureEntry> {

    override fun create(context: AppComponentContext, entry: FeedFeatureEntry): ComposableContentComponent =
        when (entry) {
            is FeedFeatureEntry.MarketsTokenDetails -> feedEntryComponentFactory.create(
                context = context,
                params = FeedEntryRoute.MarketTokenDetails(
                    token = entry.token,
                    appCurrency = entry.appCurrency,
                    shouldShowPortfolio = entry.shouldShowPortfolio,
                    analyticsParams = entry.analyticsParams?.let { params ->
                        FeedEntryRoute.MarketTokenDetails.AnalyticsParams(
                            blockchain = params.blockchain,
                            source = params.source,
                        )
                    },
                    preselectedSection = entry.preselectedSection,
                    preselectedInterval = entry.preselectedInterval,
                    shouldOpenExchanges = entry.shouldOpenExchanges,
                    exchangesCount = entry.exchangesCount,
                ),
            )
            is FeedFeatureEntry.Markets -> feedEntryComponentFactory.create(
                context = context,
                params = FeedEntryRoute.MarketTokenList(
                    preselectedOrder = entry.preselectedOrder,
                    preselectedInterval = entry.preselectedInterval,
                ),
            )
            is FeedFeatureEntry.Earn -> createEarn(context, entry)
        }

    private fun createEarn(context: AppComponentContext, entry: FeedFeatureEntry.Earn): ComposableContentComponent {
        val lockedType = entry.preselectedEarnType?.takeIf { entry.isTypeLocked }

        return if (lockedType != null) {
            earnTypeComponentFactory.create(
                context = context,
                params = EarnTypeComponent.Params(
                    type = lockedType,
                    source = entry.source,
                    shouldContinueInFeed = entry.shouldContinueInFeed,
                ),
            )
        } else {
            feedEntryComponentFactory.create(
                context = context,
                params = FeedEntryRoute.Earn(
                    preselectedEarnType = entry.preselectedEarnType,
                    preselectedNetworkId = entry.preselectedNetworkId,
                ),
            )
        }
    }
}