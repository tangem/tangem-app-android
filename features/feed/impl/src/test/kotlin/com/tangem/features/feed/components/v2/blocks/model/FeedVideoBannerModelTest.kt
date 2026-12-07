package com.tangem.features.feed.components.v2.blocks.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.media.VideoSurfaceState
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.feed.components.v2.blocks.FeedVideoBannerComponent
import com.tangem.features.feed.components.v2.createTestingCoroutineDispatcherProvider
import com.tangem.features.feed.impl.R
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class FeedVideoBannerModelTest {

    private val player: LoopingVideoController = mockk(relaxed = true)
    private val videoFactory: LoopingVideoController.Factory = mockk()
    private val videoState: LoopingVideoState = mockk()
    private val videoSurface: VideoSurfaceState = mockk()
    private val paramsContainer: ParamsContainer = mockk()

    private val params = FeedVideoBannerComponent.Params(
        caption = stringReference("Caption"),
        message = stringReference("Message"),
        poster = R.drawable.ill_collectibles_feed_banner_poster,
        video = R.raw.collectibles_feed_banner,
        diagnosticsSubject = "Test banner video",
    )

    private val running = BannerVideoConditions(
        isBlockVisible = true,
        isScreenResumed = true,
        isOnScreen = true,
        isSheetOpened = true,
        isRowSettled = true,
    )
    private val hidden = running.copy(isSheetOpened = false)

    @BeforeEach
    fun setUp() {
        clearMocks(player, videoFactory, videoState, paramsContainer)
        every { paramsContainer.require<FeedVideoBannerComponent.Params>() } returns params
        every { videoFactory.create(any(), any(), any(), any(), any()) } returns player
        every { player.state } returns MutableStateFlow(videoState)
        every { videoState.isMotionEnabled } returns true
        every { videoState.isFailed } returns false
        every { videoState.surface } returns videoSurface
    }

    @Test
    fun `GIVEN params WHEN the model is created THEN the banner shows its texts and poster without video`() = runTest {
        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val state = model.state.value
        assertThat(state.caption).isEqualTo(params.caption)
        assertThat(state.message).isEqualTo(params.message)
        assertThat(state.poster).isEqualTo(params.poster)
        assertThat(state.video).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the video not shown WHEN conditions change THEN no player is created`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.onConditionsChange(hidden)
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.video).isNull()
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the video shown, hidden and shown again WHEN conditions change THEN the clip is created once`() =
        runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            model.onConditionsChange(running)
            model.onConditionsChange(hidden)
            model.onConditionsChange(running)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                videoFactory.create(
                    scope = any(),
                    videoRes = R.raw.collectibles_feed_banner,
                    frameSize = VideoFrameSize(width = 840, height = 840),
                    diagnosticsSubject = "Test banner video",
                    onFailed = any(),
                )
            }
            assertThat(model.state.value.video).isEqualTo(videoSurface)
            model.onDestroy()
        }

    @ParameterizedTest
    @MethodSource("provideConditionsModels")
    fun `GIVEN a created player WHEN conditions change THEN it runs and is shown as they say`(
        conditionsModel: ConditionsModel,
    ) = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.onConditionsChange(running)
        clearMocks(player, answers = false)

        // Act
        model.onConditionsChange(conditionsModel.conditions)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { player.setRunning(isRunning = conditionsModel.conditions.isRunning) }
        assertThat(model.state.value.video).isEqualTo(videoSurface.takeIf { conditionsModel.conditions.isShown })
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("providePlayerStateModels")
    fun `GIVEN a shown banner WHEN the player state changes THEN the poster stands in unless it can play`(
        playerStateModel: PlayerStateModel,
    ) = runTest {
        // Arrange
        every { videoState.isMotionEnabled } returns playerStateModel.isMotionEnabled
        every { videoState.isFailed } returns playerStateModel.isFailed
        val model = createModel(testScope = this)

        // Act
        model.onConditionsChange(running)
        advanceUntilIdle()

        // Assert
        assertThat(model.state.value.video).isEqualTo(videoSurface.takeIf { playerStateModel.isVideoShown })
        model.onDestroy()
    }

    @Test
    fun `GIVEN a destroyed model WHEN the video would be shown THEN no player is created`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.onDestroy()

        // Act
        model.onConditionsChange(running)

        // Assert
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a created player WHEN destroyed THEN it is released`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        model.onConditionsChange(running)

        // Act
        model.onDestroy()

        // Assert
        verify(exactly = 1) { player.release() }
    }

    internal data class ConditionsModel(val name: String, val conditions: BannerVideoConditions) {
        override fun toString(): String = name
    }

    private fun provideConditionsModels() = listOf(
        ConditionsModel(name = "still running", conditions = running),
        ConditionsModel(name = "block hidden", conditions = running.copy(isBlockVisible = false)),
        ConditionsModel(name = "screen paused", conditions = running.copy(isScreenResumed = false)),
        ConditionsModel(name = "scrolled off screen", conditions = running.copy(isOnScreen = false)),
        ConditionsModel(name = "sheet collapsed", conditions = hidden),
        ConditionsModel(name = "row collapsing", conditions = running.copy(isRowSettled = false)),
    )

    internal data class PlayerStateModel(
        val isMotionEnabled: Boolean,
        val isFailed: Boolean,
        val isVideoShown: Boolean,
    )

    private fun providePlayerStateModels() = listOf(
        PlayerStateModel(isMotionEnabled = true, isFailed = false, isVideoShown = true),
        PlayerStateModel(isMotionEnabled = false, isFailed = false, isVideoShown = false),
        PlayerStateModel(isMotionEnabled = true, isFailed = true, isVideoShown = false),
    )

    private fun createModel(testScope: TestScope): FeedVideoBannerModel = FeedVideoBannerModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        paramsContainer = paramsContainer,
        videoFactory = videoFactory,
    )
}