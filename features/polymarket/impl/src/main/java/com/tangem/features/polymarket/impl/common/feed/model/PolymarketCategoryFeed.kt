package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventsBatchAction
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedScrollPosition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Everything one category of the feed owns: its pagination, the poller keeping it fresh and the place its list
 * was left at.
 *
 * Only the feed in front of the user polls; the others keep their pages and their freshness bookkeeping, so a
 * return refreshes exactly what went stale while the tab was away.
 */
internal class PolymarketCategoryFeed(
    val config: PolymarketEventsListConfig,
    val actionsFlow: MutableSharedFlow<PolymarketEventsBatchAction>,
    val batchFlow: PolymarketEventsBatchFlow,
    val poller: PolymarketFeedPoller,
) {

    val visibleEventIds = MutableStateFlow(emptySet<String>())

    var scrollPosition: PolymarketFeedScrollPosition? = null
}

private const val PREFETCHED_NEIGHBOURS = 5

/** The events on screen with a few neighbours each side: live data is kept ready for these. */
internal fun List<PolymarketEvent>.nearScreen(visibleIds: Set<String>): List<PolymarketEvent> {
    val first = indexOfFirst { it.id in visibleIds }
    if (first < 0) return emptyList()
    val last = indexOfLast { it.id in visibleIds }
    return subList(
        fromIndex = (first - PREFETCHED_NEIGHBOURS).coerceAtLeast(minimumValue = 0),
        toIndex = (last + PREFETCHED_NEIGHBOURS + 1).coerceAtMost(maximumValue = size),
    )
}