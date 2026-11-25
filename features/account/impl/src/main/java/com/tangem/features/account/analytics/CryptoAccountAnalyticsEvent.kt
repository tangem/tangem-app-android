package com.tangem.features.account.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

sealed class CryptoAccountAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Crypto Account", event = event, params = params) {

    class OnboardingScreenOpened(source: AnalyticsParam.ScreensSources) : CryptoAccountAnalyticsEvent(
        event = "Onboarding Screen Opened",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )
}