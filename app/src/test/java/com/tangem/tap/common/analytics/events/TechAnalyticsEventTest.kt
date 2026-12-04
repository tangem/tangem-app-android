package com.tangem.tap.common.analytics.events

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.tap.common.analytics.events.TechAnalyticsEvent.WindowObscured.ObscuredState
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TechAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a tech event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = TechAnalyticsEvent.WindowObscured(state = ObscuredState.PARTIALLY),
            expected = EventSpec(id = "[Tech] Window Obscured", params = mapOf("State" to "PARTIALLY")),
        ),
        EventModel(
            event = TechAnalyticsEvent.WindowObscured(state = ObscuredState.FULLY),
            expected = EventSpec(id = "[Tech] Window Obscured", params = mapOf("State" to "FULLY")),
        ),
        EventModel(
            event = TechAnalyticsEvent.KeyboardIdentifier(
                id = "com.example/.Ime",
                packageName = "com.example",
                isTrusted = false,
            ),
            expected = EventSpec(
                id = "[Tech] Keyboard Identifier",
                params = mapOf(
                    "Id" to "com.example/.Ime",
                    "Package" to "com.example",
                    "GPUrl" to "https://play.google.com/store/apps/details?id=com.example",
                    "isTrusted" to "false",
                ),
            ),
        ),
        EventModel(
            event = TechAnalyticsEvent.KeyboardIdentifier(
                id = "com.example/.Ime",
                packageName = null,
                isTrusted = true,
            ),
            expected = EventSpec(
                id = "[Tech] Keyboard Identifier",
                params = mapOf("Id" to "com.example/.Ime", "isTrusted" to "true"),
            ),
        ),
        EventModel(
            event = TechAnalyticsEvent.MediaTekVulnerability(
                model = "MT6789",
                manufacturer = "MediaTek",
                hardware = "mt6789",
                patch = "2026-11-01",
            ),
            expected = EventSpec(
                id = "[Tech] MediaTek Vulnerability",
                params = mapOf(
                    "SocModel" to "MT6789",
                    "SocManufacturer" to "MediaTek",
                    "SocHardware" to "mt6789",
                    "Patch" to "2026-11-01",
                ),
            ),
        ),
        EventModel(
            event = TechAnalyticsEvent.ShaderCrashDetected(
                model = "Pixel 7",
                manufacturer = "Google",
                hardware = "panther",
                androidVersion = "34",
                crashCount = "2",
            ),
            expected = EventSpec(
                id = "[Tech] Shader Crash Detected",
                params = mapOf(
                    "Model" to "Pixel 7",
                    "Manufacturer" to "Google",
                    "Hardware" to "panther",
                    "Android Version" to "34",
                    "Crash Count" to "2",
                ),
            ),
        ),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String>)
}