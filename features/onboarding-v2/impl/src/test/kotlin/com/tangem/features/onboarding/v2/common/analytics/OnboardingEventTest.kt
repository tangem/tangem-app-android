package com.tangem.features.onboarding.v2.common.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent.Backup.AccessCodeSource
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OnboardingEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an access code backup event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            name = "create access code screen opened in onboarding",
            event = OnboardingEvent.Backup.CreateAccessCodeScreenOpened(AccessCodeSource.Onboarding),
            expected = EventSpec(
                id = "[Onboarding / Backup] Create Access Code Screen Opened",
                params = mapOf("Source" to "Onboarding"),
            ),
        ),
        EventModel(
            name = "create access code screen opened in wallet settings backup",
            event = OnboardingEvent.Backup.CreateAccessCodeScreenOpened(AccessCodeSource.WalletSettingsBackup),
            expected = EventSpec(
                id = "[Onboarding / Backup] Create Access Code Screen Opened",
                params = mapOf("Source" to "Wallet Settings Backup"),
            ),
        ),
        EventModel(
            name = "setting access code started with a source",
            event = OnboardingEvent.Backup.SettingAccessCodeStarted(AccessCodeSource.WalletSettingsBackup),
            expected = EventSpec(
                id = "[Onboarding / Backup] Setting Access Code Started",
                params = mapOf("Source" to "Wallet Settings Backup"),
            ),
        ),
        EventModel(
            name = "setting access code started without a source",
            event = OnboardingEvent.Backup.SettingAccessCodeStarted(),
            expected = EventSpec(id = "[Onboarding / Backup] Setting Access Code Started"),
        ),
        EventModel(
            name = "access code set in onboarding",
            event = OnboardingEvent.Backup.AccessCodeSet(AccessCodeSource.Onboarding),
            expected = EventSpec(
                id = "[Onboarding / Backup] Access Code Set",
                params = mapOf("Source" to "Onboarding"),
            ),
        ),
        EventModel(
            name = "access code set in wallet settings backup",
            event = OnboardingEvent.Backup.AccessCodeSet(AccessCodeSource.WalletSettingsBackup),
            expected = EventSpec(
                id = "[Onboarding / Backup] Access Code Set",
                params = mapOf("Source" to "Wallet Settings Backup"),
            ),
        ),
    )

    internal data class EventModel(val name: String, val event: AnalyticsEvent, val expected: EventSpec) {
        override fun toString(): String = name
    }

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}