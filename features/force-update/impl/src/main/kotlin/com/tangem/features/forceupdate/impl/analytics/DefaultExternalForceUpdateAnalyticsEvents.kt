package com.tangem.features.forceupdate.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.features.forceupdate.ExternalForceUpdateAnalyticsEvents
import javax.inject.Inject

internal class DefaultExternalForceUpdateAnalyticsEvents @Inject constructor() : ExternalForceUpdateAnalyticsEvents {

    override fun softUpdateButtonClicked(): AnalyticsEvent =
        ForceUpdateAnalyticsEvent.ButtonUpdateApp(source = ForceUpdateAnalyticsEvent.UpdateSource.Soft)
}