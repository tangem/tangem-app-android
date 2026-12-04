package com.tangem.features.onramp.offramp

import com.tangem.core.analytics.models.AnalyticsEvent

internal sealed class OfframpAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Token / Withdraw", event = event, params = params) {

    data object ScreenOpened : OfframpAnalyticsEvent("Withdraw Screen Opened")
}