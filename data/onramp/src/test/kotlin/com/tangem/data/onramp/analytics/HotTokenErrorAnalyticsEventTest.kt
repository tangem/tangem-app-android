package com.tangem.data.onramp.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class HotTokenErrorAnalyticsEventTest {

    @Test
    fun `GIVEN an error code WHEN event built THEN id and params match the spec`() {
        // Act
        val actual = HotTokenErrorAnalyticsEvent(errorCode = "503")

        // Assert
        assertThat(actual.id).isEqualTo("[Main Screen] Hot Token Error")
        assertThat(actual.params).isEqualTo(mapOf("Error Code" to "503"))
    }
}