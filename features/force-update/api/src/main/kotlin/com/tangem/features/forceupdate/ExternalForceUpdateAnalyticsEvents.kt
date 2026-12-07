package com.tangem.features.forceupdate

import com.tangem.core.analytics.models.AnalyticsEvent

/** App update events that screens outside the force update feature send. */
interface ExternalForceUpdateAnalyticsEvents {

    /** "Update App" tapped on the soft update notice. */
    fun softUpdateButtonClicked(): AnalyticsEvent
}