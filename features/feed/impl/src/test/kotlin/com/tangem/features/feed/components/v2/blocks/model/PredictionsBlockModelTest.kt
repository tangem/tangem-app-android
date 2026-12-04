package com.tangem.features.feed.components.v2.blocks.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.media.VideoSurfaceState
import com.tangem.core.navigation.Router
import com.tangem.domain.polymarket.usecase.ObservePredictionsFeedAvailabilityUseCase
import com.tangem.features.feed.components.v2.createTestingCoroutineDispatcherProvider
import com.tangem.features.feed.impl.R
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.getEmittedValues
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
internal class PredictionsBlockModelTest {

    private val predictionsAvailability: PredictionsAvailability = mockk()
    private val observePredictionsFeedAvailability: ObservePredictionsFeedAvailabilityUseCase = mockk()
    private val featureToggles: PolymarketFeatureToggles = mockk()
    private val bannerVideo: LoopingVideoController = mockk(relaxed = true)
    private val videoFactory: LoopingVideoController.Factory = mockk()
    private val videoState: LoopingVideoState = mockk()
    private val videoSurface: VideoSurfaceState = mockk()
    private val router: Router = mockk(relaxed = true)

    private val running = BannerVideoConditions(
        isScreenResumed = true,
        isOnScreen = true,
        isSheetOpened = true,
        isRowSettled = true,
    )
    private val hidden = running.copy(isSheetOpened = false)

    @BeforeEach
    fun setUp() {
        clearMocks(
            predictionsAvailability,
            observePredictionsFeedAvailability,
            featureToggles,
            bannerVideo,
            videoFactory,
            router,
        )
        coEvery { predictionsAvailability.isAvailable() } returns true
        every { observePredictionsFeedAvailability(any()) } returns flowOf(true)
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns true
        every { videoFactory.create(any(), any(), any(), any(), any()) } returns bannerVideo
        every { bannerVideo.state } returns MutableStateFlow(videoState)
        every { videoState.isMotionEnabled } returns true
        every { videoState.isFailed } returns false
        every { videoState.surface } returns videoSurface
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN resolved experiment flag WHEN created THEN visibility follows the use case for that flag`(
        model: VisibilityModel,
    ) = runTest {
        // Arrange
        coEvery { predictionsAvailability.isAvailable() } returns model.isExperimentOn
        every { observePredictionsFeedAvailability(any()) } returns flowOf(false)
        every { observePredictionsFeedAvailability(model.isExperimentOn) } returns flowOf(model.isAvailable)

        // Act
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        advanceUntilIdle()


        // Assert
        assertThat(blockModel.isVisible.value).isEqualTo(model.isAvailable)
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN unavailable at creation WHEN refreshed after becoming available THEN block becomes visible`() =
        runTest {
            // Arrange
            coEvery { predictionsAvailability.isAvailable() } returnsMany listOf(false, true)
            every { observePredictionsFeedAvailability(false) } returns flowOf(false)
            every { observePredictionsFeedAvailability(true) } returns flowOf(true)
            val blockModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            blockModel.refreshVisibility()
            advanceUntilIdle()

            advanceUntilIdle()


            // Assert
            assertThat(blockModel.isVisible.value).isTrue()
            blockModel.onDestroy()
        }

    @Test
    fun `GIVEN the flag resolved anew WHEN the stale flow emits THEN visibility ignores it`() = runTest {
        // Arrange
        val staleAvailability = MutableStateFlow(false)
        coEvery { predictionsAvailability.isAvailable() } returnsMany listOf(false, true)
        every { observePredictionsFeedAvailability(false) } returns staleAvailability
        every { observePredictionsFeedAvailability(true) } returns flowOf(true)
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()
        blockModel.refreshVisibility()
        advanceUntilIdle()
        val visibility = getEmittedValues(blockModel.isVisible)

        // Act
        staleAvailability.value = true
        advanceUntilIdle()
        staleAvailability.value = false
        advanceUntilIdle()

        advanceUntilIdle()


        // Assert
        assertThat(visibility).containsExactly(true)
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN a created block WHEN the use case emits a new value THEN visibility updates`() = runTest {
        // Arrange
        val availability = MutableStateFlow(false)
        coEvery { predictionsAvailability.isAvailable() } returns false
        every { observePredictionsFeedAvailability(any()) } returns availability
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        availability.value = true
        advanceUntilIdle()

        advanceUntilIdle()


        // Assert
        assertThat(blockModel.isVisible.value).isTrue()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN phase two off WHEN every condition holds THEN no banner video is created or shown`() = runTest {
        // Arrange
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns false
        val blockModel = createModel(testScope = this)

        // Act
        blockModel.onBannerVideoConditionsChange(running)
        advanceUntilIdle()

        advanceUntilIdle()


        // Assert
        assertThat(blockModel.isVideoBannerEnabled).isFalse()
        assertThat(blockModel.bannerState.value.video).isNull()
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN the video not shown WHEN conditions change THEN no player is created`() = runTest {
        // Arrange
        val blockModel = createModel(testScope = this)

        // Act
        blockModel.onBannerVideoConditionsChange(hidden)

        advanceUntilIdle()


        // Assert
        assertThat(blockModel.bannerState.value.video).isNull()
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN the video shown, hidden and shown again WHEN conditions change THEN the clip is created once`() =
        runTest {
            // Arrange
            val blockModel = createModel(testScope = this)

            // Act
            blockModel.onBannerVideoConditionsChange(running)
            blockModel.onBannerVideoConditionsChange(hidden)
            blockModel.onBannerVideoConditionsChange(running)
            advanceUntilIdle()

            advanceUntilIdle()


            // Assert
            verify(exactly = 1) {
                videoFactory.create(
                    scope = any(),
                    videoRes = R.raw.polymarket_feed_banner,
                    frameSize = VideoFrameSize(width = 840, height = 840),
                    diagnosticsSubject = "Polymarket feed banner video",
                    onFailed = any(),
                )
            }
            assertThat(blockModel.bannerState.value.video).isEqualTo(videoSurface)
            blockModel.onDestroy()
        }

    @ParameterizedTest
    @MethodSource("provideConditionsModels")
    fun `GIVEN a created player WHEN conditions change THEN it runs and is shown as they say`(
        model: ConditionsModel,
    ) = runTest {
        // Arrange
        val blockModel = createModel(testScope = this)
        blockModel.onBannerVideoConditionsChange(running)
        clearMocks(bannerVideo, answers = false)

        // Act
        blockModel.onBannerVideoConditionsChange(model.conditions)

        advanceUntilIdle()


        // Assert
        verify(exactly = 1) { bannerVideo.setRunning(isRunning = model.conditions.isRunning) }
        assertThat(blockModel.bannerState.value.video).isEqualTo(videoSurface.takeIf { model.conditions.isShown })
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN a running video WHEN the banner is tapped THEN the video stops AND predictions open`() = runTest {
        // Arrange
        val blockModel = createModel(testScope = this)
        blockModel.onBannerVideoConditionsChange(running)
        clearMocks(bannerVideo, answers = false)

        // Act
        blockModel.onClick()

        advanceUntilIdle()


        // Assert
        verify(exactly = 1) { bannerVideo.setRunning(isRunning = false) }
        verify(exactly = 1) { router.push(route = PolymarketFeatureEntry(), onComplete = any()) }
        assertThat(blockModel.bannerState.value.video).isNull()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN a destroyed model WHEN the video would be shown THEN no player is created`() = runTest {
        // Arrange
        val blockModel = createModel(testScope = this)
        blockModel.onDestroy()

        // Act
        blockModel.onBannerVideoConditionsChange(running)

        advanceUntilIdle()


        // Assert
        verify(exactly = 0) { videoFactory.create(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a created player WHEN destroyed THEN it is released`() = runTest {
        // Arrange
        val blockModel = createModel(testScope = this)
        blockModel.onBannerVideoConditionsChange(running)

        // Act
        blockModel.onDestroy()

        advanceUntilIdle()


        // Assert
        verify(exactly = 1) { bannerVideo.release() }
    }

    internal data class VisibilityModel(
        val isExperimentOn: Boolean,
        val isAvailable: Boolean,
    )

    private fun provideTestModels() = listOf(
        VisibilityModel(isExperimentOn = true, isAvailable = true),
        VisibilityModel(isExperimentOn = true, isAvailable = false),
        VisibilityModel(isExperimentOn = false, isAvailable = true),
        VisibilityModel(isExperimentOn = false, isAvailable = false),
    )

    internal data class ConditionsModel(val name: String, val conditions: BannerVideoConditions) {
        override fun toString(): String = name
    }

    private fun provideConditionsModels() = listOf(
        ConditionsModel(name = "still running", conditions = running),
        ConditionsModel(name = "screen paused", conditions = running.copy(isScreenResumed = false)),
        ConditionsModel(name = "scrolled off screen", conditions = running.copy(isOnScreen = false)),
        ConditionsModel(name = "sheet collapsed", conditions = hidden),
        ConditionsModel(name = "row collapsing", conditions = running.copy(isRowSettled = false)),
    )

    private fun createModel(testScope: TestScope): PredictionsBlockModel = PredictionsBlockModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        router = router,
        predictionsAvailability = predictionsAvailability,
        observePredictionsFeedAvailability = observePredictionsFeedAvailability,
        featureToggles = featureToggles,
        videoFactory = videoFactory,
    )
}