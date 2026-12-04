package com.tangem.features.forceupdate.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

internal sealed class ForceUpdateAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Main Screen", event = event, params = params) {

    class NoticeCriticalUpdate : ForceUpdateAnalyticsEvent(event = "Notice - Critical update")

    class NoticeUnsupportedDevice : ForceUpdateAnalyticsEvent(event = "Notice - Unsupported Device")

    class NoticeOsUpdate : ForceUpdateAnalyticsEvent(event = "Notice - OS Update")

    class ButtonLater : ForceUpdateAnalyticsEvent(event = "Button - Later")

    data class ButtonUpdateApp(val source: UpdateSource) : ForceUpdateAnalyticsEvent(
        event = "Button - Update App",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )

    enum class UpdateSource(val value: String) {
        Soft("Soft"),
        Critical("Critical"),
    }
}