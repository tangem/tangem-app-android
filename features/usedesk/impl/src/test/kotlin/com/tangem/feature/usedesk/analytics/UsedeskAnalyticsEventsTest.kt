package com.tangem.feature.usedesk.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import org.junit.jupiter.api.Test

internal class UsedeskAnalyticsEventsTest {

    @Test
    fun `GIVEN collectibles source WHEN chat screen opened THEN the event carries the Collectibles source`() {
        // Act
        val event = UsedeskAnalyticsEvents.ChatScreenOpened(source = AnalyticsParam.ScreensSources.Collectibles)

        // Assert
        assertThat(event.category).isEqualTo("Support")
        assertThat(event.event).isEqualTo("Chat Screen Opened")
        assertThat(event.params).isEqualTo(mapOf("Source" to "Collectibles"))
    }
}