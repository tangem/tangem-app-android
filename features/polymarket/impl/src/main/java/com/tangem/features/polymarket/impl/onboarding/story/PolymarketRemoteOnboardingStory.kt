package com.tangem.features.polymarket.impl.onboarding.story

import com.tangem.domain.stories.ShouldShowStoriesInteractor
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.storiesv2.StoriesV2Prefetcher
import com.tangem.features.storiesv2.StoryV2Type
import javax.inject.Inject

internal class PolymarketRemoteOnboardingStory @Inject constructor(
    private val featureToggles: PolymarketFeatureToggles,
    private val storiesV2Prefetcher: StoriesV2Prefetcher,
    private val shouldShowStoriesInteractor: ShouldShowStoriesInteractor,
) {

    suspend fun load(): Boolean {
        if (!featureToggles.isPolymarketPhaseTwoEnabled) return false

        return storiesV2Prefetcher.awaitPrefetch(StoryV2Type.PREDICTIONS_ONBOARDING)
    }

    suspend fun markLegacyStoryShown() {
        shouldShowStoriesInteractor.neverToShow(StoryContentIds.STORY_POLYMARKET_ONBOARDING.id)
    }
}