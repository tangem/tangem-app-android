package com.tangem.store.features.cardsettings.impl.common

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class CardSettingsAnalyticsEventTest {

    private val events = DefaultExternalCardSettingsAnalyticsEvents()

    @Test
    fun `GIVEN external events WHEN new access code screen opened built THEN id and params match the spec`() {
        // Act
        val event = events.newAccessCodeScreenOpened()

        // Assert
        assertThat(event.id).isEqualTo("[Settings / Card Settings] New Access Code Screen Opened")
        assertThat(event.params).isEqualTo(emptyMap<String, String>())
    }
}