package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.domain.polymarket.model.PolymarketCryptoWindowPhase
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.common.isLiveForQuotes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.sample

/**
 * @property isCryptoUpDownEnabled a crypto window is then followed while it is live by the backend's clock: the
 * backend never marks one live
 */
internal class PolymarketFeedQuotes(
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase,
    private val isPhaseTwoEnabled: Boolean,
    private val isCryptoUpDownEnabled: Boolean = false,
) {

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun observe(
        feed: PolymarketCategoryFeed,
        sports: StateFlow<PolymarketSportsState>,
        isResumed: StateFlow<Boolean>,
        now: Flow<Long> = flowOf(0L),
    ): Flow<Map<String, PolymarketLiveQuote>> {
        if (!isPhaseTwoEnabled && !isCryptoUpDownEnabled) return flowOf(emptyMap())
        return channelFlow {
            var displayed = emptyMap<String, PolymarketLiveQuote>()
            combine(
                flow = feed.batchFlow.state,
                flow2 = sports,
                flow3 = feed.visibleEventIds,
                flow4 = isResumed,
                flow5 = now,
            ) { state, games, visible, resumed, nowMillis ->
                if (resumed) {
                    assetIds(
                        events = state.data.flatMap { it.data.events }.distinctBy(PolymarketEvent::id),
                        sports = games,
                        visible = visible,
                        nowMillis = nowMillis,
                    )
                } else {
                    emptySet()
                }
            }.distinctUntilChanged().collectLatest { ids ->
                displayed = displayed.filterKeys { it in ids }
                send(displayed)
                if (ids.isNotEmpty()) {
                    observeQuotes(ids).sample(BATCH_INTERVAL_MILLIS).collect { quotes ->
                        displayed = quotes.filterKeys { it in ids }
                        send(displayed)
                    }
                }
            }
        }.distinctUntilChanged()
    }

    private fun assetIds(
        events: List<PolymarketEvent>,
        sports: PolymarketSportsState,
        visible: Set<String>,
        nowMillis: Long,
    ): Set<String> {
        return events.nearScreen(visible).asSequence()
            .filter { it.isFollowed(sports.events[it.id], nowMillis) }
            .flatMap { it.markets.asSequence() }
            .flatMap { it.outcomes.asSequence() }
            .map { it.assetId }
            .filter(String::isNotBlank)
            .toSet()
    }

    private fun PolymarketEvent.isFollowed(game: PolymarketSportsState.Game?, nowMillis: Long): Boolean {
        val window = cryptoWindow?.takeIf { isCryptoUpDownEnabled }
        return if (window != null) {
            window.phaseAt(nowMillis) == PolymarketCryptoWindowPhase.LIVE
        } else {
            isPhaseTwoEnabled && isLiveForQuotes(game)
        }
    }

    private companion object {
        const val BATCH_INTERVAL_MILLIS = 300L
    }
}