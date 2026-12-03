package com.tangem.features.earn.vault.impl.product

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class VaultLockTicksTest {

    @Test
    fun `GIVEN no lock WHEN of THEN one tick and completes`() = runTest {
        // Arrange
        val ticks = ticksOf(this)

        // Act
        val actual = tickTimes(ticks, lockedUntil = null)

        // Assert
        assertThat(actual).containsExactly(0L)
    }

    @Test
    fun `GIVEN lock already over WHEN of THEN one tick and completes`() = runTest {
        // Arrange
        val ticks = ticksOf(this)

        // Act
        val actual = tickTimes(ticks, lockedUntil = START - 1.minutes)

        // Assert
        assertThat(actual).containsExactly(0L)
    }

    @Test
    fun `GIVEN lock ends in 2 min 30 s WHEN of THEN ticks on each minute boundary and at the unlock`() = runTest {
        // Arrange
        val ticks = ticksOf(this)

        // Act
        val actual = tickTimes(ticks, lockedUntil = START + 2.minutes + 30.seconds)

        // Assert
        assertThat(actual).containsExactly(0L, 30_000L, 90_000L, 150_000L).inOrder()
    }

    private fun ticksOf(scope: TestScope) =
        VaultLockTicks(timeProvider = { START.toEpochMilliseconds() + scope.currentTime })

    private suspend fun TestScope.tickTimes(ticks: VaultLockTicks, lockedUntil: Instant?): List<Long> {
        val times = mutableListOf<Long>()
        ticks.of(lockedUntil).collect { times += currentTime }
        return times
    }

    private companion object {
        val START: Instant = Instant.parse("2026-11-25T12:00:00Z")
    }
}