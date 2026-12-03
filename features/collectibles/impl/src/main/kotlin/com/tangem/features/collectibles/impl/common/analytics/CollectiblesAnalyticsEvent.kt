package com.tangem.features.collectibles.impl.common.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

internal sealed class CollectiblesAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = category, event = event, params = params) {

    class BuybackBlockaidIssue(
        resultType: BlockaidResultType,
        classification: String?,
    ) : CollectiblesAnalyticsEvent(
        category = ERRORS_CATEGORY,
        event = "Warning - Buyback Blockaid Issue",
        params = buildMap {
            put("result_type", resultType.value)
            classification?.let { put("classification", it) }
        },
    )

    enum class BlockaidResultType(val value: String) {
        Warning("warning"),
        Malicious("malicious"),
    }

    private companion object {
        const val ERRORS_CATEGORY = "Collectibles Errors"
    }
}