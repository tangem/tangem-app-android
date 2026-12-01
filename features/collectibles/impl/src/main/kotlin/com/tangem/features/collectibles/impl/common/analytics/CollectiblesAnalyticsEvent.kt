package com.tangem.features.collectibles.impl.common.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

internal sealed class CollectiblesAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = category, event = event, params = params) {

    class BuybackBlockaidWarning : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Warning - Buyback Blockaid Issue",
    )

    private companion object {
        const val ERRORS_CATEGORY = "Collectibles Errors"
    }
}