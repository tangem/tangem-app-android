package com.tangem.features.onramp.offramp

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class OfframpAnalyticsEventTest {

    @Test
    fun `GIVEN screen opened WHEN built THEN id and params match the spec`() {
        // Act
        val actual = OfframpAnalyticsEvent.ScreenOpened

        // Assert
        assertThat(actual.id).isEqualTo("[Token / Withdraw] Withdraw Screen Opened")
        assertThat(actual.params).isEmpty()
    }
}