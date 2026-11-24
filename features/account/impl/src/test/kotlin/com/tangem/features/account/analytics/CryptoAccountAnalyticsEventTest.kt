package com.tangem.features.account.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import org.junit.jupiter.api.Test

internal class CryptoAccountAnalyticsEventTest {

    @Test
    fun `GIVEN All Services source WHEN onboarding screen opened built THEN id and source match the spec`() {
        // Act
        val event = CryptoAccountAnalyticsEvent.OnboardingScreenOpened(
            source = AnalyticsParam.ScreensSources.AllServices,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Crypto Account] Onboarding Screen Opened")
        assertThat(event.params).isEqualTo(mapOf("Source" to "All Services"))
    }
}