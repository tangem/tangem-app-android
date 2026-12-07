package com.tangem.features.allservices.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

/** Sent by the intros All Services shows before a service, under that service's own category. */
internal class AllServicesIntroOpenedEvent(
    category: String,
    source: AnalyticsParam.ScreensSources,
) : AnalyticsEvent(
    category = category,
    event = "Onboarding Screen Opened",
    params = mapOf(AnalyticsParam.Key.SOURCE to source.value),
)