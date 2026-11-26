package com.tangem.core.abtests.manager.impl

import com.amplitude.analytics.connector.AnalyticsEvent
import com.amplitude.analytics.connector.EventBridge
import com.amplitude.experiment.Exposure
import com.amplitude.experiment.ExposureTrackingProvider

/**
 * Logs `$exposure` through the analytics SDK, the event the SDK's own connector provider sends: that provider is internal
 * to the SDK, and an exposure built here (not by a client) has no public constructor either.
 */
internal class AmplitudeExposureTracker(private val eventBridge: EventBridge) : ExposureTrackingProvider {

    override fun track(exposure: Exposure) {
        track(
            flagKey = exposure.flagKey,
            variant = exposure.variant,
            experimentKey = exposure.experimentKey,
            metadata = exposure.metadata,
        )
    }

    fun track(flagKey: String, variant: String?, experimentKey: String?, metadata: Map<String, Any?>? = null) {
        val properties = mapOf(
            FLAG_KEY to flagKey,
            VARIANT to variant,
            EXPERIMENT_KEY to experimentKey,
            METADATA to metadata,
        )
        @Suppress("UNCHECKED_CAST")
        eventBridge.logEvent(AnalyticsEvent(EVENT_TYPE, properties.filterValues { it != null } as Map<String, Any>))
    }

    private companion object {
        const val EVENT_TYPE = "\$exposure"
        const val FLAG_KEY = "flag_key"
        const val VARIANT = "variant"
        const val EXPERIMENT_KEY = "experiment_key"
        const val METADATA = "metadata"
    }
}