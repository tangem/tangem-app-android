package com.tangem.core.abtests.manager.impl

import com.amplitude.analytics.connector.AnalyticsEvent
import com.amplitude.analytics.connector.EventBridge
import com.google.common.truth.Truth.assertThat
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class AmplitudeExposureTrackerTest {

    private val eventBridge: EventBridge = mockk()
    private val event = slot<AnalyticsEvent>()

    private val tracker = AmplitudeExposureTracker(eventBridge)

    @BeforeEach
    fun resetMocks() {
        clearMocks(eventBridge)
        event.clear()
        every { eventBridge.logEvent(capture(event)) } just Runs
    }

    @Test
    fun `GIVEN an assigned variant WHEN track THEN exposure event is logged with flag variant and experiment`() {
        // Act
        tracker.track(flagKey = "twi_1720_all_services", variant = "treatment", experimentKey = "exp-1")

        // Assert
        assertThat(event.captured.eventType).isEqualTo("\$exposure")
        assertThat(event.captured.eventProperties).isEqualTo(
            mapOf("flag_key" to "twi_1720_all_services", "variant" to "treatment", "experiment_key" to "exp-1"),
        )
    }

    @Test
    fun `GIVEN no experiment key WHEN track THEN it is left out of the event`() {
        // Act
        tracker.track(flagKey = "twi_1720_all_services", variant = "treatment", experimentKey = null)

        // Assert
        assertThat(event.captured.eventProperties).isEqualTo(
            mapOf("flag_key" to "twi_1720_all_services", "variant" to "treatment"),
        )
    }
}