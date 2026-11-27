package com.tangem.feature.stories.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.ComposableContentComponent

interface StoriesComponent : ComposableContentComponent {

    data class Params(
        val storyId: String,
        val nextScreen: FeatureEntry? = null,
        val screenSource: String,
        val shouldMarkAsSeenOnClose: Boolean = true,
    )

    interface Factory : ComponentFactory<Params, StoriesComponent>
}