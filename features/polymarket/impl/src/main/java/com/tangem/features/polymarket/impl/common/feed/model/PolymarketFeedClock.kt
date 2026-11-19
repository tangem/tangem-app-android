package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.features.polymarket.impl.common.secondTicks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformWhile

/**
 * The backend's time the crypto Up/Down cards of a feed are drawn at.
 *
 * @property clock `null` when such cards are not drawn: the time then stands still
 */
internal class PolymarketFeedClock(private val clock: PolymarketServerClock?) {

    fun nowMillis(): Long = clock?.nowMillis() ?: 0L

    /**
     * Ticks each second while the feed is on screen and a window that is not over is near the screen. Otherwise the
     * time stands still, so a feed with nothing to count down in sight is not redrawn.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(feeds: Flow<PolymarketCategoryFeed>, isResumed: StateFlow<Boolean>): Flow<Long> {
        clock ?: return flowOf(nowMillis())
        val lastWindowEnd = feeds
            .flatMapLatest { feed ->
                combine(feed.batchFlow.state, feed.visibleEventIds) { state, visibleIds ->
                    state.data.flatMap { it.data.events }
                        .distinctBy(PolymarketEvent::id)
                        .nearScreen(visibleIds)
                        .mapNotNull { it.cryptoWindow?.end?.toEpochMilli() }
                        .maxOrNull()
                }
            }
            .distinctUntilChanged()
        return combine(lastWindowEnd, isResumed) { endMillis, resumed -> endMillis.takeIf { resumed } }
            .flatMapLatest { endMillis ->
                if (endMillis == null) {
                    flowOf(clock.nowMillis())
                } else {
                    clock.secondTicks().transformWhile { now ->
                        emit(now)
                        now < endMillis
                    }
                }
            }
    }
}