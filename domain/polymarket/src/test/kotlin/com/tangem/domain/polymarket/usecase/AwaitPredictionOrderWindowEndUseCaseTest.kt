package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AwaitPredictionOrderWindowEndUseCaseTest {

    @Test
    fun `GIVEN the window has ended WHEN awaited THEN returns the clock at once`() = runTest {
        // Arrange
        val useCase = AwaitPredictionOrderWindowEndUseCase(clock = { END_MILLIS + 5 })

        // Act
        val actual = useCase(endMillis = END_MILLIS)

        // Assert
        assertThat(actual).isEqualTo(END_MILLIS + 5)
        assertThat(testScheduler.currentTime).isEqualTo(0L)
    }

    @Test
    fun `GIVEN the clock reads exactly the end WHEN awaited THEN the window is over`() = runTest {
        // Arrange
        val useCase = AwaitPredictionOrderWindowEndUseCase(clock = { END_MILLIS })

        // Act
        val actual = useCase(endMillis = END_MILLIS)

        // Assert
        assertThat(actual).isEqualTo(END_MILLIS)
        assertThat(testScheduler.currentTime).isEqualTo(0L)
    }

    @Test
    fun `GIVEN the window ends in 2500 ms WHEN awaited THEN returns at the end`() = runTest {
        // Arrange
        val useCase = AwaitPredictionOrderWindowEndUseCase(clock = { END_MILLIS - 2_500 + testScheduler.currentTime })

        // Act
        val actual = async { useCase(endMillis = END_MILLIS) }
        advanceTimeBy(delayTimeMillis = 2_499)
        runCurrent()
        val isOverEarly = actual.isCompleted
        advanceTimeBy(delayTimeMillis = 1)
        runCurrent()

        // Assert
        assertThat(isOverEarly).isFalse()
        assertThat(actual.await()).isEqualTo(END_MILLIS)
        assertThat(testScheduler.currentTime).isEqualTo(2_500L)
    }

    @Test
    fun `GIVEN the clock is corrected past the end WHEN a check passes THEN returns the corrected clock`() = runTest {
        // Arrange
        var offsetMillis = END_MILLIS - 60_000
        val useCase = AwaitPredictionOrderWindowEndUseCase(clock = { offsetMillis + testScheduler.currentTime })

        // Act
        val actual = async { useCase(endMillis = END_MILLIS) }
        runCurrent()
        offsetMillis = END_MILLIS + 10_000
        advanceTimeBy(delayTimeMillis = WINDOW_END_CHECK_MILLIS - 1)
        runCurrent()
        val isOverEarly = actual.isCompleted
        advanceTimeBy(delayTimeMillis = 1)
        runCurrent()

        // Assert
        assertThat(isOverEarly).isFalse()
        assertThat(actual.await()).isEqualTo(END_MILLIS + 10_000 + WINDOW_END_CHECK_MILLIS)
    }

    @Test
    fun `GIVEN the clock passes the end between its two reads WHEN awaited THEN it is read again after 1 ms`() =
        runTest {
            // Arrange
            val reads = ArrayDeque(listOf(END_MILLIS - 1, END_MILLIS + 1, END_MILLIS + 2))
            val useCase = AwaitPredictionOrderWindowEndUseCase(clock = { reads.removeFirst() })

            // Act
            val actual = useCase(endMillis = END_MILLIS)

            // Assert
            assertThat(actual).isEqualTo(END_MILLIS + 2)
            assertThat(testScheduler.currentTime).isEqualTo(1L)
            assertThat(reads).isEmpty()
        }

    @Test
    fun `GIVEN a wait in progress WHEN it is cancelled THEN the clock is no longer read`() = runTest {
        // Arrange
        var reads = 0
        val useCase = AwaitPredictionOrderWindowEndUseCase(
            clock = {
                reads++
                END_MILLIS - 60_000 + testScheduler.currentTime
            },
        )
        val actual = async { useCase(endMillis = END_MILLIS) }
        runCurrent()

        // Act
        actual.cancel()
        advanceTimeBy(delayTimeMillis = 60_000)
        runCurrent()

        // Assert
        assertThat(actual.isCancelled).isTrue()
        assertThat(reads).isEqualTo(2)
    }

    private companion object {
        const val END_MILLIS = 1_300_000L
    }
}