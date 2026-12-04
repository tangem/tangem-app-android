package com.tangem.data.onramp.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

internal class HotTokenErrorAnalyticsEvent(errorCode: String) : AnalyticsEvent(
    category = "Main Screen",
    event = "Hot Token Error",
    params = mapOf(AnalyticsParam.Key.ERROR_CODE to errorCode),
)