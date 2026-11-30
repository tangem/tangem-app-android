package com.tangem.features.polymarket.impl.onboarding.story

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.storiesv2.StoriesV2Component
import com.tangem.features.storiesv2.StoryV2Source
import com.tangem.features.storiesv2.StoryV2Type
import javax.inject.Inject

internal class PolymarketOnboardingStoryComponent(
    appComponentContext: AppComponentContext,
    storiesV2ComponentFactory: StoriesV2Component.Factory,
    actionHandler: PolymarketOnboardingStoryActionHandler,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val player: StoriesV2Component = storiesV2ComponentFactory.create(
        context = child(key = PLAYER_KEY),
        params = StoriesV2Component.Params(
            type = StoryV2Type.PREDICTIONS_ONBOARDING,
            source = StoryV2Source.PREDICTIONS,
            onAction = actionHandler::handle,
            onResult = { router.pop() },
            shouldSkipOnDeliveryFailure = true,
        ),
    )

    @Composable
    override fun Content(modifier: Modifier) {
        player.Content(modifier)
    }

    class Factory @Inject constructor(
        private val storiesV2ComponentFactory: StoriesV2Component.Factory,
        private val actionHandler: PolymarketOnboardingStoryActionHandler,
    ) {

        fun create(appComponentContext: AppComponentContext) = PolymarketOnboardingStoryComponent(
            appComponentContext = appComponentContext,
            storiesV2ComponentFactory = storiesV2ComponentFactory,
            actionHandler = actionHandler,
        )
    }

    private companion object {
        const val PLAYER_KEY = "predictionsOnboardingStory"
    }
}