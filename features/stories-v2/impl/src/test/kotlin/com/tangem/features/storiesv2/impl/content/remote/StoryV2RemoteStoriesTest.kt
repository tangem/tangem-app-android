package com.tangem.features.storiesv2.impl.content.remote

import com.google.common.truth.Truth.assertThat
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.storiesv2.StoryV2Type
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

internal class StoryV2RemoteStoriesTest {

    private val polymarketFeatureToggles: PolymarketFeatureToggles = mockk()
    private val remoteStories = StoryV2RemoteStories(polymarketFeatureToggles)

    @Test
    fun `GIVEN phase two is on WHEN slugs read THEN the predictions story is requested`() {
        // Arrange
        givenPhaseTwo(isEnabled = true)

        // Act
        val slugs = remoteStories.slugs

        // Assert
        assertThat(slugs).containsExactly("hardware_upgrade", "predictions_onboarding").inOrder()
        assertThat(remoteStories.types)
            .containsExactly(StoryV2Type.HARDWARE_UPGRADE, StoryV2Type.PREDICTIONS_ONBOARDING)
    }

    @Test
    fun `GIVEN phase two is off WHEN slugs read THEN only the hardware upgrade story is requested`() {
        // Arrange
        givenPhaseTwo(isEnabled = false)

        // Act
        val slugs = remoteStories.slugs

        // Assert
        assertThat(slugs).containsExactly("hardware_upgrade")
        assertThat(remoteStories.types).containsExactly(StoryV2Type.HARDWARE_UPGRADE)
    }

    private fun givenPhaseTwo(isEnabled: Boolean) {
        every { polymarketFeatureToggles.isPolymarketPhaseTwoEnabled } returns isEnabled
    }
}