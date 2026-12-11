package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventsBatchAction
import com.tangem.domain.polymarket.model.PolymarketEventsBatchFlow
import com.tangem.domain.polymarket.model.PolymarketEventsListConfig
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketFeedScrollPosition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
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
) : PolymarketWindowList {

    override val events: Flow<List<PolymarketEvent>> = batchFlow.state
        .map { state -> state.data.flatMap { it.data.events }.distinctBy(PolymarketEvent::id) }

    override val loadedEvents: Flow<List<PolymarketEvent>> = batchFlow.state
        .filter { state -> state.status.hasLoadedPages() }
        .map { state -> state.data.flatMap { it.data.events }.distinctBy(PolymarketEvent::id) }
        .distinctUntilChanged()

    override val visibleEventIds = MutableStateFlow(emptySet<String>())

    override val isLiveWindowsList = config.filter in WINDOW_LENGTHS

    var scrollPosition: PolymarketFeedScrollPosition? = null

    @Volatile
    override var windowsReadAtMillis: Long? = null

    override fun reloadPages() = poller.refreshLoadedPagesAhead()

    override fun refreshAfterReconnect() = poller.refreshLoadedPages()
}

private val WINDOW_LENGTHS = setOf(
    CryptoPeriod.FiveMinutes,
    CryptoPeriod.FifteenMinutes,
    CryptoPeriod.OneHour,
    CryptoPeriod.FourHours,
    CryptoPeriod.Daily,
)

private const val PREFETCHED_NEIGHBOURS = 5

internal fun List<PolymarketEvent>.nearScreen(visibleIds: Set<String>): List<PolymarketEvent> {
    val first = indexOfFirst { it.id in visibleIds }
    if (first < 0) return emptyList()
    val last = indexOfLast { it.id in visibleIds }
    return subList(
        fromIndex = (first - PREFETCHED_NEIGHBOURS).coerceAtLeast(minimumValue = 0),
        toIndex = (last + PREFETCHED_NEIGHBOURS + 1).coerceAtMost(maximumValue = size),
    )
}