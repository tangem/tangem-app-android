package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.pagination.PaginationStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** A paged list of events whose crypto Up/Down windows are reloaded as they end. */
internal interface PolymarketWindowList {

    val events: Flow<List<PolymarketEvent>>

    val loadedEvents: Flow<List<PolymarketEvent>>

    val visibleEventIds: StateFlow<Set<String>>

    /** The backend lists only live windows: an ended one means it has not moved on yet. */
    val isLiveWindowsList: Boolean

    var windowsReadAtMillis: Long?

    fun reloadPages()

    fun refreshAfterReconnect()
}

internal fun PaginationStatus<*>.hasLoadedPages(): Boolean = this is PaginationStatus.Paginating ||
    this is PaginationStatus.NextBatchLoading ||
    this is PaginationStatus.EndOfPagination

/** Reads the loaded pages of a list again soon after a crypto Up/Down window near the screen has ended. */
internal class PolymarketFeedWindowReload(
    private val clock: PolymarketServerClock?,
    private val reload: (PolymarketWindowList) -> Unit = PolymarketWindowList::reloadPages,
) {

    suspend fun watch(lists: Flow<PolymarketWindowList>, isResumed: StateFlow<Boolean>) {
        val clock = clock ?: return
        lists.collectLatest { list -> Watch(list, clock).run(isResumed) }
    }

    private inner class Watch(private val feed: PolymarketWindowList, private val clock: PolymarketServerClock) {

        private var endedWindowReloads = 0

        suspend fun run(isResumed: StateFlow<Boolean>) {
            combine(feed.events, feed.visibleEventIds, isResumed) { events, visibleIds, resumed ->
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
                val isRetry = feed.isLiveWindowsList &&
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
    }
}