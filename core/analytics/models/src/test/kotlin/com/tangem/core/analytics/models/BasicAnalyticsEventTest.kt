package com.tangem.core.analytics.models

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

internal class BasicAnalyticsEventTest {

    @Nested
    inner class ButtonSupport {

        @Test
        fun `GIVEN a screen source WHEN Request Support built THEN only Source is sent`() {
            // Act
            val event = Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay)

            // Assert
            assertThat(event.id).isEqualTo("[Basic] Request Support")
            assertThat(event.params).isEqualTo(mapOf("Source" to "Tangem Pay"))
        }

        @Test
        fun `GIVEN a Pay Source ID and destination WHEN Request Support built THEN Source and Destination are sent`() {
            // Act
            val event = Basic.ButtonSupport(sourceId = "card_screen_menu", destination = "desk")

            // Assert
            assertThat(event.id).isEqualTo("[Basic] Request Support")
            assertThat(event.params).isEqualTo(mapOf("Source" to "card_screen_menu", "Destination" to "desk"))
        }
    }
}