package com.tangem.utils.coroutines

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class ReplayOnForegroundTest {

    @Test
    fun `GIVEN the app on the screen WHEN replay THEN the block runs once and the job completes`() = runTest {
        // Arrange
        val foreground = MutableStateFlow(true)
        var runs = 0

        // Act
        val job = replayOnForeground(foreground) { runs++ }
        runCurrent()

        // Assert
        assertThat(runs).isEqualTo(1)
        assertThat(job.isCompleted).isTrue()
    }

    @Test
    fun `GIVEN the app in the background WHEN replay THEN the block waits for the screen`() = runTest {
        // Arrange
        val foreground = MutableStateFlow(false)
        var runs = 0
        val job = replayOnForeground(foreground) { runs++ }

        // Act
        runCurrent()
        val runsInBackground = runs
        foreground.value = true
        runCurrent()

        // Assert
        assertThat(runsInBackground).isEqualTo(0)
        assertThat(runs).isEqualTo(1)
        assertThat(job.isCompleted).isTrue()
    }

    @Test
    fun `GIVEN a running block WHEN the app goes to the background and returns THEN it is cancelled and starts anew`() =
        runTest {
            // Arrange
            val foreground = MutableStateFlow(true)
            var starts = 0
            var cancellations = 0
            val job = replayOnForeground(foreground) {
                starts++
                try {
                    awaitCancellation()
                } catch (e: CancellationException) {
                    cancellations++
                    throw e
                }
            }
            runCurrent()

            // Act
            foreground.value = false
            runCurrent()
            val cancellationsInBackground = cancellations
            foreground.value = true
            runCurrent()

            // Assert
            assertThat(cancellationsInBackground).isEqualTo(1)
            assertThat(starts).isEqualTo(2)
            assertThat(job.isActive).isTrue()
            job.cancel()
        }

    @Test
    fun `GIVEN a block that has finished WHEN the app leaves and returns THEN the block does not run again`() =
        runTest {
            // Arrange
            val foreground = MutableStateFlow(true)
            var runs = 0
            val job = replayOnForeground(foreground) { runs++ }
            runCurrent()

            // Act
            foreground.value = false
            runCurrent()
            foreground.value = true
            runCurrent()

            // Assert
            assertThat(runs).isEqualTo(1)
            assertThat(job.isCompleted).isTrue()
        }

    @Test
    fun `GIVEN a block that fails WHEN replay THEN the job fails with its error`() = runTest {
        // Arrange
        val foreground = MutableStateFlow(true)
        val error = IllegalStateException("broken")
        val handled = mutableListOf<Throwable>()
        val scope = CoroutineScope(
            SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, e -> handled += e },
        )

        // Act
        val job = scope.replayOnForeground(foreground) { throw error }
        runCurrent()

        // Assert
        assertThat(job.isCancelled).isTrue()
        assertThat(handled.single()).isInstanceOf(IllegalStateException::class.java)
        assertThat(handled.single()).hasMessageThat().isEqualTo("broken")
    }

    @Test
    fun `GIVEN an app scope that knows nothing of the screen WHEN foreground is read THEN the app is always on it`() =
        runTest {
            // Arrange
            val appScope = object : AppCoroutineScope {
                override val coroutineContext = this@runTest.coroutineContext
            }

            // Act
            val actual = appScope.isForeground.first()

            // Assert
            assertThat(actual).isTrue()
        }
}