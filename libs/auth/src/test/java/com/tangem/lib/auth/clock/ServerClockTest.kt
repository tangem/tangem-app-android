package com.tangem.lib.auth.clock

import com.google.common.truth.Truth.assertThat
import com.tangem.lib.auth.AuthFeatureToggles
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class ServerClockTest {

    private var deviceNow = Instant.parse("2026-12-09T10:00:00Z")
    private var elapsedRealtimeMillis = 5_000_000L
    private var isServerTimeEnabled = true

    private val serverClock = ServerClock(
        deviceClock = object : Clock {
            override fun now(): Instant = deviceNow
        },
        elapsedRealtimeMillis = { elapsedRealtimeMillis },
        authFeatureToggles = object : AuthFeatureToggles {
            override val isServerTimeEnabled: Boolean get() = this@ServerClockTest.isServerTimeEnabled
        },
    )

    @Test
    fun `GIVEN no backend answer yet WHEN now THEN returns device time`() {
        assertThat(serverClock.now()).isEqualTo(deviceNow)
    }

    @Test
    fun `GIVEN backend answer WHEN time passes THEN backend time moves with the monotonic clock`() {
        // Arrange
        val serverTime = deviceNow - 7.minutes
        serverClock.sync(serverTime)

        // Act
        elapsedRealtimeMillis += 30.seconds.inWholeMilliseconds
        deviceNow += 30.seconds

        // Assert
        assertThat(serverClock.now()).isEqualTo(serverTime + 30.seconds)
    }

    @Test
    fun `GIVEN backend answer WHEN device clock set by hand THEN backend time does not move`() {
        // Arrange
        val serverTime = deviceNow + 3.minutes
        serverClock.sync(serverTime)

        // Act
        deviceNow += 2.hours

        // Assert
        assertThat(serverClock.now()).isEqualTo(serverTime)
    }

    @Test
    fun `GIVEN earlier backend answer WHEN another answer arrives THEN the latest one wins`() {
        // Arrange
        serverClock.sync(deviceNow - 7.minutes)
        elapsedRealtimeMillis += 1.seconds.inWholeMilliseconds
        val latestServerTime = deviceNow + 1.minutes

        // Act
        serverClock.sync(latestServerTime)

        // Assert
        assertThat(serverClock.now()).isEqualTo(latestServerTime)
    }

    @Test
    fun `GIVEN toggle off WHEN backend answer arrives THEN returns device time`() {
        // Arrange
        isServerTimeEnabled = false

        // Act
        serverClock.sync(deviceNow - 7.minutes)

        // Assert
        assertThat(serverClock.now()).isEqualTo(deviceNow)
    }

    @Test
    fun `GIVEN backend answer taken WHEN toggle turned off THEN returns device time`() {
        // Arrange
        serverClock.sync(deviceNow - 7.minutes)

        // Act
        isServerTimeEnabled = false

        // Assert
        assertThat(serverClock.now()).isEqualTo(deviceNow)
    }
}