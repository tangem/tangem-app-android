package com.tangem.features.allservices.impl.intro

import com.tangem.features.allservices.impl.analytics.AllServicesAnalyticsEvent
import com.tangem.features.feed.v2.FeedSection

/** A market section of the shtorka that All Services introduces before opening it. */
internal enum class AllServicesMarket(
    val section: FeedSection,
    val item: AllServicesAnalyticsEvent.Item,
    val analyticsCategory: String,
) {
    Crypto(
        section = FeedSection.Crypto,
        item = AllServicesAnalyticsEvent.Item.Cryptocurrencies,
        analyticsCategory = "Crypto",
    ),
    RealWorldAssets(
        section = FeedSection.Assets,
        item = AllServicesAnalyticsEvent.Item.RealWorldAssets,
        analyticsCategory = "Real Assets",
    ),
}