package com.tangem.data.txhistory.retry

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.IOException
import kotlin.random.Random

internal class LoadRetryTest {

    private val retry = LoadRetry(
        maxRetries = MAX_RETRIES,
        baseDelayMillis = BASE_DELAY_MILLIS,
        jitterMillis = 0,
        random = Random.Default,
    )

    @Test
    fun `GIVEN a call that succeeds WHEN run THEN its value is returned at once`() = runTest {
        // Arrange
        var calls = 0

        // Act
        val actual = retry.run(DESCRIPTION) {
            calls++
            "page"
        }

        // Assert
        assertThat(actual).isEqualTo("page")
        assertThat(calls).isEqualTo(1)
        assertThat(currentTime).isEqualTo(0L)
    }

    @Test
    fun `GIVEN a call that fails three times WHEN run THEN it is asked again after doubling pauses and its value returned`() =
        runTest {
            // Arrange
            val callTimes = mutableListOf<Long>()

            // Act
            val actual = retry.run(DESCRIPTION) {
                callTimes += currentTime
                if (callTimes.size <= 3) throw IOException("rate limit") else "page"
            }

            // Assert
            assertThat(actual).isEqualTo("page")
            assertThat(callTimes).containsExactly(0L, 1_000L, 3_000L, 7_000L).inOrder()
        }

    @Test
    fun `GIVEN a call that always fails WHEN run THEN it gives up after max retries with the last error as the cause`() =
        runTest {
            // Arrange
            val errors = mutableListOf<Throwable>()

            // Act
            val actual = giveUpOf {
                retry.run(DESCRIPTION) {
                    val error = IOException("try ${errors.size}")
                    errors += error
                    throw error
                }
            }

            // Assert
            assertThat(actual).isInstanceOf(LoadGaveUpException::class.java)
            assertThat(actual).hasCauseThat().isSameInstanceAs(errors.last())
            assertThat(errors).hasSize(MAX_RETRIES + 1)
            assertThat(currentTime).isEqualTo(7_000L)
        }

    @Test
    fun `GIVEN a call that fails with an illegal argument WHEN run THEN it gives up at once`() = runTest {
        // Arrange
        val error = IllegalArgumentException("wrong cursor")
        var calls = 0

        // Act
        val actual = giveUpOf {
            retry.run(DESCRIPTION) {
                calls++
                throw error
            }
        }

        // Assert
        assertThat(actual).isInstanceOf(LoadGaveUpException::class.java)
        assertThat(actual).hasCauseThat().isSameInstanceAs(error)
        assertThat(calls).isEqualTo(1)
        assertThat(currentTime).isEqualTo(0L)
    }

    @Test
    fun `GIVEN a call that keeps failing WHEN the caller is cancelled in a pause THEN the retrying stops`() = runTest {
        // Arrange
        var calls = 0
        val running = launch {
            retry.run(DESCRIPTION) {
                calls++
                throw IOException("rate limit")
            }
        }
        advanceTimeBy(1_500L)

        // Act
        running.cancel()
        advanceUntilIdle()

        // Assert
        assertThat(running.isCancelled).isTrue()
        assertThat(calls).isEqualTo(2)
    }

    @Test
    fun `GIVEN a call that is cancelled WHEN run THEN the cancellation passes through and it is not retried`() =
        runTest {
            // Arrange
            val cancellation = CancellationException("stopped")
            var calls = 0

            // Act
            val actual = try {
                retry.run(DESCRIPTION) {
                    calls++
                    throw cancellation
                }
            } catch (e: CancellationException) {
                e
            }

            // Assert
            assertThat(actual).isSameInstanceAs(cancellation)
            assertThat(calls).isEqualTo(1)
        }

    @ParameterizedTest
    @ValueSource(ints = [1, 42, 2026])
    fun `GIVEN a jitter WHEN a call keeps failing THEN every pause stays within its base give or take the jitter`(
        seed: Int,
    ) = runTest {
        // Arrange
        val jittered = LoadRetry(
            maxRetries = MAX_RETRIES,
            baseDelayMillis = BASE_DELAY_MILLIS,
            jitterMillis = JITTER_MILLIS,
            random = Random(seed),
        )
        val callTimes = mutableListOf<Long>()

        // Act
        giveUpOf {
            jittered.run(DESCRIPTION) {
                callTimes += currentTime
                throw IOException("rate limit")
            }
        }

        // Assert
        val pauses = callTimes.zipWithNext { earlier, later -> later - earlier }
        assertThat(pauses).hasSize(MAX_RETRIES)
        pauses.forEachIndexed { retry, pause ->
            val base = BASE_DELAY_MILLIS shl retry
            assertThat(pause).isIn(Range.closed(base - JITTER_MILLIS, base + JITTER_MILLIS))
        }
    }

    private suspend fun giveUpOf(block: suspend () -> Unit): LoadGaveUpException? = try {
        block()
        null
    } catch (e: LoadGaveUpException) {
        e
    }

    private companion object {
        const val DESCRIPTION = "a page"
        const val MAX_RETRIES = 3
        const val BASE_DELAY_MILLIS = 1_000L
        const val JITTER_MILLIS = 500L
    }
}