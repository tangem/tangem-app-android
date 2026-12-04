package com.tangem.domain.polymarket

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

internal class PolymarketServerClockTest {

    @Test
    fun `GIVEN a server clock WHEN it is read as a Clock THEN millis and instant are the server time`() {
        // Arrange
        var serverNow = SERVER_NOW
        val clock = PolymarketServerClock { serverNow }.asClock()

        // Act
        serverNow += ELAPSED

        // Assert
        assertThat(clock.millis()).isEqualTo(SERVER_NOW + ELAPSED)
        assertThat(clock.instant()).isEqualTo(Instant.ofEpochMilli(SERVER_NOW + ELAPSED))
    }

    @Test
    fun `GIVEN a server clock read as a Clock WHEN its zone is changed THEN it keeps the server time`() {
        // Arrange
        val clock = PolymarketServerClock { SERVER_NOW }.asClock()

        // Act
        val zoned = clock.withZone(BERLIN)

        // Assert
        assertThat(zoned.zone).isEqualTo(BERLIN)
        assertThat(zoned.millis()).isEqualTo(SERVER_NOW)
    }

    private companion object {
        const val SERVER_NOW = 1_789_430_400_750L
        const val ELAPSED = 5_000L
        val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
    }
}