package com.tangem.features.forceupdate.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ForceUpdateAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an app update event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = ForceUpdateAnalyticsEvent.NoticeCriticalUpdate(),
            expected = EventSpec(id = "[Main Screen] Notice - Critical update"),
        ),
        EventModel(
            event = ForceUpdateAnalyticsEvent.NoticeUnsupportedDevice(),
            expected = EventSpec(id = "[Main Screen] Notice - Unsupported Device"),
        ),
        EventModel(
            event = ForceUpdateAnalyticsEvent.NoticeOsUpdate(),
            expected = EventSpec(id = "[Main Screen] Notice - OS Update"),
        ),
        EventModel(
            event = ForceUpdateAnalyticsEvent.ButtonLater(),
            expected = EventSpec(id = "[Main Screen] Button - Later"),
        ),
        EventModel(
            event = ForceUpdateAnalyticsEvent.ButtonUpdateApp(ForceUpdateAnalyticsEvent.UpdateSource.Critical),
            expected = EventSpec(id = "[Main Screen] Button - Update App", params = mapOf("Source" to "Critical")),
        ),
        EventModel(
            event = DefaultExternalForceUpdateAnalyticsEvents().softUpdateButtonClicked(),
            expected = EventSpec(id = "[Main Screen] Button - Update App", params = mapOf("Source" to "Soft")),
        ),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}