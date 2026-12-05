package com.tangem.features.callprotection.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

internal sealed class CallProtectionAnalyticsEvent(
    event: String,
) : AnalyticsEvent(category = "Call Protection", event = event) {

    class BannerShown : CallProtectionAnalyticsEvent(event = "Banner Shown")

    class DescriptionShown : CallProtectionAnalyticsEvent(event = "Description Shown")

    class GotItClicked : CallProtectionAnalyticsEvent(event = "Button - Got It")

    class SupportClicked : CallProtectionAnalyticsEvent(event = "Button - Support")
}