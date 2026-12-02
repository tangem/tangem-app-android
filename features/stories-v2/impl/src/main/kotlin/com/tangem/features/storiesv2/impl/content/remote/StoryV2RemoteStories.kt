package com.tangem.features.storiesv2.impl.content.remote

import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.storiesv2.StoryV2Type
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class StoryV2RemoteStories @Inject constructor(
    private val polymarketFeatureToggles: PolymarketFeatureToggles,
) {

    val types: List<StoryV2Type>
        get() = StoryV2Registry.remoteTypes.filter(::isReleased)

    val slugs: List<String>
        get() = types.mapNotNull(StoryV2Registry::slugOf).distinct().sorted()

    private fun isReleased(type: StoryV2Type): Boolean = when (type) {
        StoryV2Type.PREDICTIONS_ONBOARDING -> polymarketFeatureToggles.isPolymarketPhaseTwoEnabled
        StoryV2Type.ONBOARDING,
        StoryV2Type.HARDWARE_UPGRADE,
        -> true
    }
}