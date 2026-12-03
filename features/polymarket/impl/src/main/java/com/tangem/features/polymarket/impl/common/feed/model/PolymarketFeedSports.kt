package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.usecase.ObservePolymarketSportsStateUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** One selection owns the score history, even when refresh replaces its pages; pausing releases the socket. */
internal class PolymarketFeedSports(
    private val observeSports: ObservePolymarketSportsStateUseCase,
    private val isEnabled: Boolean,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(lists: Flow<PolymarketWindowList>, isResumed: StateFlow<Boolean>): Flow<PolymarketSportsState> {
        if (!isEnabled) return flowOf(PolymarketSportsState(emptyMap()))

        return flow {
            var lastRevision = 0L
            val events = lists.flatMapLatest { it.loadedEvents }
            emitAll(
                combine(observeSports(events, isResumed), lists) { state, list ->
                    if (state.resnapshotRevision > lastRevision) {
                        lastRevision = state.resnapshotRevision
                        list.refreshAfterReconnect()
                    }
                    state
                }.distinctUntilChanged(),
            )
        }
    }
}