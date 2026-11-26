package com.tangem.features.collectibles.impl.stories.video

import com.google.common.truth.Truth.assertThat
import com.tangem.core.media.RemoteClipCache
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

internal class CollectiblesStoriesPreloaderTest {

    private val cache: RemoteClipCache = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(cache)
        coEvery { cache.download(any()) } returns Unit
    }

    @Test
    fun `GIVEN some clips on disk WHEN preload THEN only the missing ones are downloaded`() = runTest {
        // Arrange
        every { cache.isFullyCached(any()) } answers { firstArg<String>() != CLIP_2_URL }
        val preloader = createPreloader(testScope = this)

        // Act
        preloader.preload()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { cache.download(any()) }
        coVerify(exactly = 1) { cache.download(CLIP_2_URL) }
    }

    @Test
    fun `GIVEN a clip fails to download WHEN preload THEN the rest are still downloaded`() = runTest {
        // Arrange
        every { cache.isFullyCached(any()) } returns false
        coEvery { cache.download(CLIP_1_URL) } throws IOException("network")
        val preloader = createPreloader(testScope = this)

        // Act
        preloader.preload()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 5) { cache.download(any()) }
    }

    @Test
    fun `GIVEN every clip on disk WHEN isReady THEN true`() = runTest {
        // Arrange
        every { cache.isFullyCached(any()) } returns true

        // Act
        val actual = createPreloader(testScope = this).isReady()

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN a clip missing WHEN isReady THEN false`() = runTest {
        // Arrange
        every { cache.isFullyCached(any()) } answers { firstArg<String>() != CLIP_2_URL }

        // Act
        val actual = createPreloader(testScope = this).isReady()

        // Assert
        assertThat(actual).isFalse()
    }

    private fun createPreloader(testScope: TestScope) = CollectiblesStoriesPreloader(
        cache = cache,
        appScope = TestAppCoroutineScope(testScope.coroutineContext),
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
    )

    private companion object {
        const val BASE_URL = "https://s3.eu-central-1.amazonaws.com/tangem.api/packs/stories"
        const val CLIP_1_URL = "$BASE_URL/stories_onboarding_slide_1.mp4"
        const val CLIP_2_URL = "$BASE_URL/stories_onboarding_slide_2.mp4"
    }
}