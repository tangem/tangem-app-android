package com.tangem.feature.walletsettings.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class ExportHistoryAnalyticsEventTest {

    @Test
    fun `GIVEN share button WHEN event read THEN id follows the spec and there are no params`() {
        // Act
        val actual = ExportHistoryAnalyticsEvent.ButtonShare

        // Assert
        assertThat(actual.id).isEqualTo("[Transaction History] Button - Share")
        assertThat(actual.params).isEmpty()
    }
}