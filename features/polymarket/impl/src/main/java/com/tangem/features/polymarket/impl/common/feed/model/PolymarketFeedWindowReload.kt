package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketCategoryFilter.CryptoPeriod
import com.tangem.domain.polymarket.model.PolymarketEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Reads the loaded pages of a feed again soon after a crypto Up/Down window near the screen has ended. */
internal class PolymarketFeedWindowReload(
    private val clock: PolymarketServerClock?,
    private val reload: (PolymarketCategoryFeed) -> Unit = { feed -> feed.poller.refreshLoadedPagesAhead() },
) {

    suspend fun watch(feeds: Flow<PolymarketCategoryFeed>, isResumed: StateFlow<Boolean>) {
        val clock = clock ?: return
        feeds.collectLatest { feed -> Watch(feed, clock).run(isResumed) }
    }

    private inner class Watch(private val feed: PolymarketCategoryFeed, private val clock: PolymarketServerClock) {

        /** The backend lists only live windows under these filters: an ended one means it has not moved on yet. */
        private val isLiveWindowsList = feed.config.filter in WINDOW_LENGTHS

        private var endedWindowReloads = 0

        suspend fun run(isResumed: StateFlow<Boolean>) {
            combine(feed.batchFlow.state, feed.visibleEventIds, isResumed) { state, visibleIds, resumed ->
                val events = state.data.flatMap { it.data.events }.distinctBy(PolymarketEvent::id)
                if (feed.windowsReadAtMillis == null && events.isNotEmpty()) {
                    feed.windowsReadAtMillis = clock.nowMillis()
                }
                if (resumed) {
                    events.nearScreen(visibleIds).mapNotNull { it.cryptoWindow?.end?.toEpochMilli() }
                } else {
                    emptyList()
                }
            }.distinctUntilChanged().collectLatest(::reloadAtEnds)
        }

        private suspend fun reloadAtEnds(windowEnds: List<Long>) {
            if (windowEnds.isEmpty()) return
            while (true) {
                val readAt = feed.windowsReadAtMillis ?: return
                val isRetry = isLiveWindowsList &&
                    endedWindowReloads < MAX_ENDED_WINDOW_RELOADS &&
                    windowEnds.any { it <= readAt }
                val reloadAtMillis = if (isRetry) {
                    readAt + ENDED_WINDOW_RETRY_MILLIS
                } else {
                    val nearestEnd = windowEnds.filter { it > readAt }.minOrNull() ?: return
                    nearestEnd + WINDOW_END_RELOAD_MILLIS
                }
                delay((reloadAtMillis - clock.nowMillis()).coerceAtLeast(minimumValue = 0))
                endedWindowReloads = if (isRetry) endedWindowReloads + 1 else 0
                feed.windowsReadAtMillis = maxOf(clock.nowMillis(), reloadAtMillis)
                reload(feed)
            }
        }
    }

    private companion object {
        const val WINDOW_END_RELOAD_MILLIS = 2_000L
        const val ENDED_WINDOW_RETRY_MILLIS = 5_000L
        const val MAX_ENDED_WINDOW_RELOADS = 4
        val WINDOW_LENGTHS = setOf(
            CryptoPeriod.FiveMinutes,
            CryptoPeriod.FifteenMinutes,
            CryptoPeriod.OneHour,
            CryptoPeriod.FourHours,
            CryptoPeriod.Daily,
        )
    }
}