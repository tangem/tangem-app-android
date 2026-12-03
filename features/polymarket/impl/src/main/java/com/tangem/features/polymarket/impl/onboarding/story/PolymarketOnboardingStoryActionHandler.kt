package com.tangem.features.polymarket.impl.onboarding.story

import com.tangem.core.navigation.deeplink.DeeplinkLauncher
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.features.storiesv2.StoriesV2PendingAction
import com.tangem.features.storiesv2.StoryV2ActionTarget
import javax.inject.Inject

internal class PolymarketOnboardingStoryActionHandler @Inject constructor(
    private val urlOpener: UrlOpener,
    private val deeplinkLauncher: DeeplinkLauncher,
) {

    fun handle(action: StoriesV2PendingAction) {
        action.end()

        when (val target = action.target) {
            is StoryV2ActionTarget.Web -> urlOpener.openUrl(target.url)
            is StoryV2ActionTarget.Deeplink -> deeplinkLauncher.launch(target.uri)
            is StoryV2ActionTarget.Screen -> Unit
        }
    }
}