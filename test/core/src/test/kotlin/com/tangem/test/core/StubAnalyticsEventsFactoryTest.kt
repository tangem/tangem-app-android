package com.tangem.test.core

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import org.junit.jupiter.api.Test

internal class StubAnalyticsEventsFactoryTest {

    private val events = stubAnalyticsEventsFactory<SampleAnalyticsEvents>()

    @Test
    fun `GIVEN a stub WHEN a method is called THEN the event carries the method and its arguments`() {
        // Act
        val actual = events.screenOpened(source = "Settings", count = 2)

        // Assert
        assertThat(actual).isEqualTo(
            AnalyticsEvent(
                category = "SampleAnalyticsEvents",
                event = "screenOpened",
                params = mapOf("arg0" to "Settings", "arg1" to "2"),
            ),
        )
    }

    @Test
    fun `GIVEN a stub WHEN called with other arguments THEN the events differ`() {
        // Act
        val first = events.screenOpened(source = "Settings", count = 2)
        val second = events.screenOpened(source = "Main", count = 2)

        // Assert
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun `GIVEN a default argument WHEN omitted THEN the default value is recorded`() {
        // Act
        val actual = events.buttonClicked()

        // Assert
        assertThat(actual.params).isEqualTo(mapOf("arg0" to "null"))
    }

    @Test
    fun `GIVEN a method without arguments WHEN called THEN the event has no params`() {
        // Act
        val actual = events.closed()

        // Assert
        assertThat(actual).isEqualTo(AnalyticsEvent(category = "SampleAnalyticsEvents", event = "closed"))
    }

    interface SampleAnalyticsEvents {
        fun screenOpened(source: String, count: Int): AnalyticsEvent
        fun buttonClicked(source: String? = null): AnalyticsEvent
        fun closed(): AnalyticsEvent
    }
}