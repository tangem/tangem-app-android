package com.tangem.feature.stories.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.stories.api.StoriesComponent
import com.tangem.feature.stories.api.StoriesFeatureEntry
import javax.inject.Inject

internal class DefaultStoriesComponentFactory @Inject constructor(
    private val storiesComponentFactory: StoriesComponent.Factory,
) : FeatureComponentFactory<StoriesFeatureEntry> {

    override fun create(context: AppComponentContext, entry: StoriesFeatureEntry): ComposableContentComponent {
        return storiesComponentFactory.create(
            context = context,
            params = StoriesComponent.Params(
                storyId = entry.storyId,
                nextScreen = entry.nextScreen,
                screenSource = entry.screenSource,
                shouldMarkAsSeenOnClose = entry.shouldMarkAsSeenOnClose,
            ),
        )
    }
}