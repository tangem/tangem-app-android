package com.tangem.features.feed.entry

import com.tangem.core.navigation.FeatureEntry

// TODO: Remove once feed hosts its inner screens in its own childStack instead of the root stack
internal sealed interface FeedInnerRoute : FeatureEntry {

    data class News(
        val categoryId: Int? = null,
    ) : FeedInnerRoute

    data class NewsDetails(val newsId: Int) : FeedInnerRoute
}