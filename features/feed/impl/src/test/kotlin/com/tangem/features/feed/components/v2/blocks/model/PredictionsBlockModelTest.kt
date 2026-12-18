package com.tangem.features.feed.components.v2.blocks.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.Router
import com.tangem.domain.polymarket.usecase.ObservePredictionsFeedAvailabilityUseCase
import com.tangem.features.feed.components.v2.createTestingCoroutineDispatcherProvider
import com.tangem.features.polymarket.api.PolymarketEntrySource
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

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionsBlockModelTest {

    private val predictionsAvailability: PredictionsAvailability = mockk()
    private val observePredictionsFeedAvailability: ObservePredictionsFeedAvailabilityUseCase = mockk()
    private val featureToggles: PolymarketFeatureToggles = mockk()
    private val router: Router = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        clearMocks(predictionsAvailability, observePredictionsFeedAvailability, featureToggles, router)
        coEvery { predictionsAvailability.isAvailable() } returns true
        every { observePredictionsFeedAvailability(any()) } returns flowOf(true)
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns true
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

        // Assert
        assertThat(blockModel.isVisible.value).isTrue()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN phase two off WHEN the model is created THEN the video banner is disabled`() = runTest {
        // Arrange
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns false

        // Act
        val blockModel = createModel(testScope = this)

        // Assert
        assertThat(blockModel.isVideoBannerEnabled).isFalse()
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN a shown block WHEN it is tapped THEN predictions open`() = runTest {
        // Arrange
        val blockModel = createModel(testScope = this)

        // Act
        blockModel.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.push(
                route = PolymarketFeatureEntry(entrySource = PolymarketEntrySource.TANGEM_FEED),
                onComplete = any(),
            )
        }
        blockModel.onDestroy()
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

    private fun createModel(testScope: TestScope): PredictionsBlockModel = PredictionsBlockModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        router = router,
        predictionsAvailability = predictionsAvailability,
        observePredictionsFeedAvailability = observePredictionsFeedAvailability,
        featureToggles = featureToggles,
    )
}