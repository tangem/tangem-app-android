package com.tangem.features.polymarket.impl.common

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone

internal class PolymarketEventFormattingTest {

    @ParameterizedTest
    @CsvSource(
        "2026-12-10T01:00:00Z, Asia/Jerusalem, 'Dec 10, 2026, 3:00 AM'",
        "2026-12-10T01:00:00.750Z, Asia/Jerusalem, 'Dec 10, 2026, 3:00 AM'",
        "2026-12-10T01:00:00Z, America/New_York, 'Dec 9, 2026, 8:00 PM'",
        "2026-12-10T01:00:00Z, UTC, 'Dec 10, 2026, 1:00 AM'",
    )
    fun `GIVEN UTC instant and zone WHEN formatLocalDate THEN formats date and time in that zone without suffix`(
        rawInstant: String,
        zoneId: String,
        expected: String,
    ) {
        // Arrange
        val instant = Instant.parse(rawInstant)

        // Act
        val actual = PolymarketEventFormatting.formatLocalDate(instant = instant, zone = ZoneId.of(zoneId))

        // Assert
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN default time zone changes WHEN formatLocalDate THEN reads current system time zone`() {
        // Arrange
        val instant = Instant.parse("2026-12-10T01:00:00Z")
        val original = TimeZone.getDefault()

        try {
            // Act
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jerusalem"))
            val inJerusalem = PolymarketEventFormatting.formatLocalDate(instant)
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val inNewYork = PolymarketEventFormatting.formatLocalDate(instant)

            // Assert
            assertThat(inJerusalem).isEqualTo("Dec 10, 2026, 3:00 AM")
            assertThat(inNewYork).isEqualTo("Dec 9, 2026, 8:00 PM")
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `GIVEN UTC timestamp WHEN formatEasternDate THEN renders US Eastern Time with ET suffix`() {
        // Act
        val actual = PolymarketEventFormatting.formatEasternDate("2026-12-10T01:00:00Z")

        // Assert
        assertThat(actual).isEqualTo("Dec 9, 2026, 8:00 PM ET")
    }
}