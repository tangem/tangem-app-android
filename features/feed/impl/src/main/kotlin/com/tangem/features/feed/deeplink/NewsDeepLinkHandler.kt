package com.tangem.features.feed.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.features.feed.entry.FeedInnerRoute
import javax.inject.Inject

internal class NewsDeepLinkHandler @Inject constructor() : DeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        val router = request.router
        val queryParams = request.queryParams
        val newsId = queryParams[NEWS_ID_KEY]?.toIntOrNull()
        if (newsId != null) {
            router.push(FeedInnerRoute.NewsDetails(newsId = newsId))
            return
        }

        router.push(FeedInnerRoute.News(categoryId = queryParams[CATEGORY_ID_KEY]?.toIntOrNull()))
    }

    companion object {
        const val DEEPLINK_KEY = "tangem://news"
    }
}

private const val CATEGORY_ID_KEY = "category_id"
private const val NEWS_ID_KEY = "news_id"