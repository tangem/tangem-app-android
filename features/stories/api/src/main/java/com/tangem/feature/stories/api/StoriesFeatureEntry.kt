package com.tangem.feature.stories.api

import com.tangem.core.navigation.FeatureEntry

data class StoriesFeatureEntry(
    val storyId: String,
    val nextScreen: FeatureEntry? = null,
    val screenSource: String,
    val shouldMarkAsSeenOnClose: Boolean = true,
) : FeatureEntry