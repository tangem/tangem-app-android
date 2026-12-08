package com.tangem.store.features.appsettings.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AppSettingsAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN event WHEN built THEN id and params match spec`(model: EventModel) {
        // Act
        val event = model.event

        // Assert
        assertThat(event.id).isEqualTo(model.expectedId)
        assertThat(event.params).isEqualTo(model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = AppSettingsAnalyticsEvent.SaveAccessCodeSwitcherChanged(AnalyticsParam.OnOffState.On),
            expectedId = "[Settings / App Settings] Save Access Code Switcher Changed",
            expectedParams = mapOf("State" to "On"),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.SaveAccessCodeSwitcherChanged(AnalyticsParam.OnOffState.Off),
            expectedId = "[Settings / App Settings] Save Access Code Switcher Changed",
            expectedParams = mapOf("State" to "Off"),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.ButtonEnableBiometricAuthentication(),
            expectedId = "[Settings / App Settings] Button - Enable Biometric Authentication",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.MainCurrencyChanged(currencyType = "US Dollar (USD) — $"),
            expectedId = "[Settings / App Settings] Main Currency Changed",
            expectedParams = mapOf("Currency Type" to "US Dollar (USD) — $"),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.ThemeSwitched(AppSettingsAnalyticsEvent.ThemeSwitched.Theme.System),
            expectedId = "[Settings / App Settings] App Theme Switched",
            expectedParams = mapOf("State" to "System"),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.ThemeSwitched(AppSettingsAnalyticsEvent.ThemeSwitched.Theme.Dark),
            expectedId = "[Settings / App Settings] App Theme Switched",
            expectedParams = mapOf("State" to "Dark"),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.ThemeSwitched(AppSettingsAnalyticsEvent.ThemeSwitched.Theme.Light),
            expectedId = "[Settings / App Settings] App Theme Switched",
            expectedParams = mapOf("State" to "Light"),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.EnableBiometrics(),
            expectedId = "[Settings / App Settings] Notice - Enable Biometric",
            expectedParams = emptyMap(),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.HideBalanceChanged(AnalyticsParam.OnOffState.On),
            expectedId = "[Settings / App Settings] Hide Balance Changed",
            expectedParams = mapOf("State" to "On"),
        ),
        EventModel(
            event = AppSettingsAnalyticsEvent.HideBalanceChanged(AnalyticsParam.OnOffState.Off),
            expectedId = "[Settings / App Settings] Hide Balance Changed",
            expectedParams = mapOf("State" to "Off"),
        ),
    )

    data class EventModel(
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    )
}