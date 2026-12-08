package com.tangem.store.features.appsettings.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

internal sealed class AppSettingsAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Settings / App Settings", event = event, params = params) {

    class SaveAccessCodeSwitcherChanged(isEnabled: Boolean) : AppSettingsAnalyticsEvent(
        event = "Save Access Code Switcher Changed",
        params = mapOf("State" to isEnabled.toOnOff()),
    )

    class ButtonEnableBiometricAuthentication : AppSettingsAnalyticsEvent(
        event = "Button - Enable Biometric Authentication",
    )

    class MainCurrencyChanged(currencyType: String) : AppSettingsAnalyticsEvent(
        event = "Main Currency Changed",
        params = mapOf("Currency Type" to currencyType),
    )

    class ThemeSwitched(theme: Theme) : AppSettingsAnalyticsEvent(
        event = "App Theme Switched",
        params = mapOf("State" to theme.value),
    ) {
        enum class Theme(val value: String) {
            System("System"),
            Dark("Dark"),
            Light("Light"),
        }
    }

    class EnableBiometrics : AppSettingsAnalyticsEvent(event = "Notice - Enable Biometric")

    class HideBalanceChanged(isEnabled: Boolean) : AppSettingsAnalyticsEvent(
        event = "Hide Balance Changed",
        params = mapOf("State" to isEnabled.toOnOff()),
    )
}

private fun Boolean.toOnOff(): String = if (this) "On" else "Off"