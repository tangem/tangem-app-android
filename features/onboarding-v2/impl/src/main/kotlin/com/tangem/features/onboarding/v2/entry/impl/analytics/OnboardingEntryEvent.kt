package com.tangem.features.onboarding.v2.entry.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

internal sealed class OnboardingEntryEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category, event, params) {

    data class BiometricScreenOpened(
        val source: AnalyticsParam.ScreensSources,
    ) : OnboardingEntryEvent(
        category = BIOMETRIC_CATEGORY,
        event = "Biometric Screen Opened",
        params = mapOf(SOURCE to source.value),
    )

    data class Biometric(
        val state: State,
        val source: AnalyticsParam.ScreensSources? = null,
    ) : OnboardingEntryEvent(
        category = BIOMETRIC_CATEGORY,
        event = "Biometry",
        params = buildMap {
            put(STATE, state.name)
            source?.let { put(SOURCE, it.value) }
        },
    ) {
        enum class State {
            On, Off
        }
    }
}

private const val BIOMETRIC_CATEGORY = "Onboarding / Biometric"
private const val STATE = "State"
private const val SOURCE = "Source"