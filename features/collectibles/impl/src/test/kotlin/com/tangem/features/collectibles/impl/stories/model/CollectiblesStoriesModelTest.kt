package com.tangem.features.collectibles.impl.stories.model

import android.view.SurfaceView
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.navigation.Router
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoryVideoPlayer
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class CollectiblesStoriesModelTest {

    private val router: Router = mockk(relaxed = true)
    private val videoPlayer: CollectiblesStoryVideoPlayer = mockk(relaxed = true)
    private val videoPlayerFactory: CollectiblesStoryVideoPlayer.Factory = mockk()
    private val isWaitingForVideo = MutableStateFlow(false)

    @BeforeEach
    fun resetMocks() {
        clearMocks(router, videoPlayer, videoPlayerFactory)
        isWaitingForVideo.value = false
        every { videoPlayer.isWaitingForVideo } returns isWaitingForVideo
        every { videoPlayerFactory.create(any()) } returns videoPlayer
    }

    @Test
    fun `GIVEN stories opened WHEN next slide clicked THEN index moves forward`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onNextSlideClick()

        // Assert
        assertThat(model.uiState.value.currentIndex).isEqualTo(1)
        model.onDestroy()
    }

    @Test
    fun `GIVEN first slide WHEN previous slide clicked THEN index stays at zero`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onPreviousSlideClick()

        // Assert
        assertThat(model.uiState.value.currentIndex).isEqualTo(0)
        model.onDestroy()
    }

    @Test
    fun `GIVEN last slide WHEN next slide clicked THEN index holds`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        val lastIndex = model.uiState.value.slides.lastIndex
        repeat(lastIndex) { model.uiState.value.onNextSlideClick() }

        // Act
        model.uiState.value.onNextSlideClick()

        // Assert
        assertThat(model.uiState.value.currentIndex).isEqualTo(lastIndex)
        model.onDestroy()
    }

    @Test
    fun `GIVEN intermediate slide WHEN continue clicked THEN index moves forward and no navigation`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onContinueClick()

        // Assert
        assertThat(model.uiState.value.currentIndex).isEqualTo(1)
        verify(exactly = 0) { router.pop(onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN last slide WHEN continue clicked THEN pops the stack`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        val lastIndex = model.uiState.value.slides.lastIndex
        repeat(lastIndex) { model.uiState.value.onNextSlideClick() }

        // Act
        model.uiState.value.onContinueClick()

        // Assert
        verify(exactly = 1) { router.pop(onComplete = any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN stories opened WHEN close clicked THEN pops the stack`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.uiState.value.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop(onComplete = any()) }
        model.onDestroy()
    }

    @Nested
    inner class Video {

        @Test
        fun `GIVEN stories opened WHEN model created THEN the first clip plays`() = runTest {
            // Act
            val model = createModel(testScope = this)

            // Assert
            verify(exactly = 1) { videoPlayerFactory.create(CLIP_URLS) }
            verify(exactly = 1) { videoPlayer.playSlide(slideIndex = 0) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the clip loading WHEN the player reports it THEN the bar waits until it is ready`() = runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            isWaitingForVideo.value = true
            advanceUntilIdle()
            val whileLoading = model.uiState.value.isWaitingForVideo
            isWaitingForVideo.value = false
            advanceUntilIdle()

            // Assert
            assertThat(whileLoading).isTrue()
            assertThat(model.uiState.value.isWaitingForVideo).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN a slide playing WHEN next slide clicked THEN the same player moves to the next clip`() = runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            model.uiState.value.onNextSlideClick()

            // Assert
            verify(exactly = 1) { videoPlayerFactory.create(any()) }
            verify(exactly = 1) { videoPlayer.playSlide(slideIndex = 1) }
            verify(exactly = 0) { videoPlayer.release() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the last slide WHEN next slide clicked THEN the clip is not touched`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            val lastIndex = model.uiState.value.slides.lastIndex
            repeat(lastIndex) { model.uiState.value.onNextSlideClick() }

            // Act
            model.uiState.value.onNextSlideClick()

            // Assert
            verify(exactly = 1) { videoPlayer.playSlide(slideIndex = lastIndex) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a slide playing WHEN held and released THEN the clip pauses and resumes`() = runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            model.uiState.value.onHoldChange(true)
            model.uiState.value.onHoldChange(false)

            // Assert
            verifyOrder {
                videoPlayer.setRunning(false)
                videoPlayer.setRunning(true)
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a slide playing WHEN the screen goes to background and back THEN the bar waits until it returns`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this)

                // Act
                model.setInForeground(inForeground = false)
                val inBackground = model.uiState.value.isInForeground
                model.setInForeground(inForeground = true)

                // Assert
                assertThat(inBackground).isFalse()
                assertThat(model.uiState.value.isInForeground).isTrue()
                model.onDestroy()
            }

        @Test
        fun `GIVEN a held slide WHEN the screen comes back from background THEN the clip stays paused`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.uiState.value.onHoldChange(true)
            model.setInForeground(inForeground = false)

            // Act
            model.setInForeground(inForeground = true)

            // Assert
            verify(exactly = 0) { videoPlayer.setRunning(true) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a surface WHEN attached and detached THEN the player gets the same view`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            val surfaceView: SurfaceView = mockk()

            // Act
            model.uiState.value.onSurfaceAttach(surfaceView)
            model.uiState.value.onSurfaceDetach(surfaceView)

            // Assert
            verifyOrder {
                videoPlayer.attachSurface(surfaceView)
                videoPlayer.detachSurface(surfaceView)
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN stories opened WHEN the model is destroyed THEN the player is released`() = runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            model.onDestroy()

            // Assert
            verify(exactly = 1) { videoPlayer.release() }
        }
    }

    private fun createModel(testScope: TestScope): CollectiblesStoriesModel {
        return CollectiblesStoriesModel(
            router = router,
            videoPlayerFactory = videoPlayerFactory,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        )
    }

    private companion object {
        const val BASE_URL = "https://s3.eu-central-1.amazonaws.com/tangem.api/packs/stories"
        val CLIP_URLS = (1..5).map { number -> "$BASE_URL/stories_onboarding_slide_$number.mp4" }
    }
}