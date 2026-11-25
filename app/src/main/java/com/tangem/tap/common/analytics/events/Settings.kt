package com.tangem.tap.common.analytics.events

import com.tangem.core.analytics.models.AnalyticsEvent

/**
[REDACTED_AUTHOR]
 */
sealed class Settings(
    category: String = "Settings",
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category, event, params) {

    sealed class AppSettings(
        event: String,
        params: Map<String, String> = emptyMap(),
    ) : Settings(category = "Settings / App Settings", event = event, params = params) {

        class MainCurrencyChanged(currencyType: String) : AppSettings(
            event = "Main Currency Changed",
            params = mapOf("Currency Type" to currencyType),
        )
    }
}