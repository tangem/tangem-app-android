package com.tangem.features.feed.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.feed.entry.components.FeedEntryComponent
import com.tangem.features.feed.entry.components.FeedEntryRoute
import javax.inject.Inject

// TODO: Remove once feed hosts its inner screens in its own childStack instead of the root stack
internal class FeedInnerComponentFactory @Inject constructor(
    private val feedEntryComponentFactory: FeedEntryComponent.Factory,
) : FeatureComponentFactory<FeedInnerRoute> {

    override fun create(context: AppComponentContext, entry: FeedInnerRoute): ComposableContentComponent =
        when (entry) {
            is FeedInnerRoute.News -> feedEntryComponentFactory.create(
                context = context,
                params = FeedEntryRoute.NewsList(
                    preselectedCategoryId = entry.categoryId,
                ),
            )
            is FeedInnerRoute.NewsDetails -> feedEntryComponentFactory.create(
                context = context,
                params = FeedEntryRoute.NewsDetail(
                    articleId = entry.newsId,
                    preselectedArticlesId = listOf(entry.newsId),
                ),
            )
        }
}