package com.tangem.features.earn.impl.di

import com.google.common.truth.Truth.assertThat
import com.tangem.core.media.RemoteClipCache
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class SerialDownloadClipCacheTest {

    private val delegate: RemoteClipCache = mockk()

    private val cache = SerialDownloadClipCache(delegate)

    @BeforeEach
    fun resetMocks() {
        clearMocks(delegate)
    }

    @Test
    fun `GIVEN a download of a url in progress WHEN the same url is requested THEN it waits and is not written twice`() =
        runTest {
            // Arrange
            val firstDownload = CompletableDeferred<Unit>()
            var isCached = false
            every { delegate.isFullyCached(URL) } answers { isCached }
            coEvery { delegate.download(URL) } coAnswers {
                firstDownload.await()
                isCached = true
            }
            launch { cache.download(URL) }
            runCurrent()

            // Act
            val second = launch { cache.download(URL) }
            runCurrent()
            val isSecondWaiting = second.isActive
            firstDownload.complete(Unit)
            advanceUntilIdle()

            // Assert
            assertThat(isSecondWaiting).isTrue()
            coVerify(exactly = 1) { delegate.download(URL) }
        }

    @Test
    fun `GIVEN a download of a url in progress WHEN another url is requested THEN it is not held`() = runTest {
        // Arrange
        every { delegate.isFullyCached(any()) } returns false
        coEvery { delegate.download(URL) } coAnswers { CompletableDeferred<Unit>().await() }
        coEvery { delegate.download(OTHER_URL) } returns Unit
        val first = launch { cache.download(URL) }
        runCurrent()

        // Act
        cache.download(OTHER_URL)

        // Assert
        coVerify(exactly = 1) { delegate.download(OTHER_URL) }
        first.cancel()
    }

    @Test
    fun `GIVEN a cancelled download of a url WHEN the url is requested again THEN it is downloaded`() = runTest {
        // Arrange
        every { delegate.isFullyCached(URL) } returns false
        coEvery { delegate.download(URL) } coAnswers { CompletableDeferred<Unit>().await() }
        val cancelled = launch { cache.download(URL) }
        runCurrent()
        cancelled.cancel()
        coEvery { delegate.download(URL) } returns Unit

        // Act
        cache.download(URL)

        // Assert
        coVerify(exactly = 2) { delegate.download(URL) }
    }

    private companion object {
        const val URL = "https://clips/lending-dark.mp4"
        const val OTHER_URL = "https://clips/vault-dark.mp4"
    }
}