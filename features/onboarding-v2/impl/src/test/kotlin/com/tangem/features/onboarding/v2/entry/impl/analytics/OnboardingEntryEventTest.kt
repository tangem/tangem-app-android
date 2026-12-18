package com.tangem.features.onboarding.v2.entry.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.features.onboarding.v2.entry.impl.analytics.OnboardingEntryEvent.Biometric.State
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OnboardingEntryEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a biometric event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            name = "biometric screen opened",
            event = OnboardingEntryEvent.BiometricScreenOpened(ScreensSources.ExistingWallet),
            expected = EventSpec(
                id = "[Onboarding / Biometric] Biometric Screen Opened",
                params = mapOf("Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            name = "biometry on with a source",
            event = OnboardingEntryEvent.Biometric(State.On, ScreensSources.ExistingWallet),
            expected = EventSpec(
                id = "[Onboarding / Biometric] Biometry",
                params = mapOf("State" to "On", "Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            name = "biometry off without a source",
            event = OnboardingEntryEvent.Biometric(State.Off),
            expected = EventSpec(id = "[Onboarding / Biometric] Biometry", params = mapOf("State" to "Off")),
        ),
    )

    internal data class EventModel(val name: String, val event: AnalyticsEvent, val expected: EventSpec) {
        override fun toString(): String = name
    }

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}