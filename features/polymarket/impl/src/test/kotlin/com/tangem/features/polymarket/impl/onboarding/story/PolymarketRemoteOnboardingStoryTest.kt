package com.tangem.features.polymarket.impl.onboarding.story

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.stories.ShouldShowStoriesInteractor
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.storiesv2.StoriesV2Prefetcher
import com.tangem.features.storiesv2.StoryV2Type
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class PolymarketRemoteOnboardingStoryTest {

    private val featureToggles: PolymarketFeatureToggles = mockk()
    private val storiesV2Prefetcher: StoriesV2Prefetcher = mockk()
    private val shouldShowStoriesInteractor: ShouldShowStoriesInteractor = mockk()

    private val story = PolymarketRemoteOnboardingStory(
        featureToggles = featureToggles,
        storiesV2Prefetcher = storiesV2Prefetcher,
        shouldShowStoriesInteractor = shouldShowStoriesInteractor,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(featureToggles, storiesV2Prefetcher, shouldShowStoriesInteractor)
    }

    @Test
    fun `GIVEN phase two is off WHEN load THEN returns false without prefetching`() = runTest {
        // Arrange
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns false

        // Act
        val actual = story.load()

        // Assert
        assertThat(actual).isFalse()
        coVerify(exactly = 0) { storiesV2Prefetcher.awaitPrefetch(any()) }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN phase two is on WHEN load THEN returns the prefetch result`(isPrefetched: Boolean) = runTest {
        // Arrange
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns true
        coEvery { storiesV2Prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING) } returns isPrefetched

        // Act
        val actual = story.load()

        // Assert
        assertThat(actual).isEqualTo(isPrefetched)
    }

    @Test
    fun `GIVEN the remote story is shown WHEN markLegacyStoryShown THEN the legacy story is never shown again`() =
        runTest {
            // Arrange
            coEvery { shouldShowStoriesInteractor.neverToShow(any()) } just Runs

            // Act
            story.markLegacyStoryShown()

            // Assert
            coVerify(exactly = 1) { shouldShowStoriesInteractor.neverToShow("polymarket-onboarding") }
        }
}