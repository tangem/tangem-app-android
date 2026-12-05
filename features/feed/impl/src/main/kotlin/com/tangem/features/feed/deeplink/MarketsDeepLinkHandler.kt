package com.tangem.features.feed.deeplink

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.markets.PreselectedMarketsInterval
import com.tangem.domain.markets.PreselectedMarketsOrder
import com.tangem.features.feed.entry.components.FeedFeatureEntry
import javax.inject.Inject

internal class MarketsDeepLinkHandler @Inject constructor() : DeepLinkHandler {

    override fun handle(request: DeepLinkRequest) {
        val queryParams = request.queryParams
        request.router.push(
            FeedFeatureEntry.Markets(
                preselectedOrder = PreselectedMarketsOrder.parse(queryParams[ORDER_KEY]),
                preselectedInterval = PreselectedMarketsInterval.parse(queryParams[INTERVAL_KEY]),
            ),
        )
    }

    companion object {
        const val DEEPLINK_KEY = "tangem://markets"
    }
}

private const val ORDER_KEY = "order"
private const val INTERVAL_KEY = "interval"