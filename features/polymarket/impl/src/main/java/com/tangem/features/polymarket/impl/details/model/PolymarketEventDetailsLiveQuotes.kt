package com.tangem.features.polymarket.impl.details.model

import androidx.annotation.MainThread
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@MainThread
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
internal class PolymarketEventDetailsLiveQuotes(
    private val scope: CoroutineScope,
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase,
) {

    val state: StateFlow<Map<String, PolymarketLiveQuote>>
        field = MutableStateFlow<Map<String, PolymarketLiveQuote>>(emptyMap())

    private val trackedAssetIds = MutableStateFlow<Set<String>>(emptySet())
    private var isResumed = false
    private val followJob = JobHolder()

    fun follow(assetIds: Set<String>) {
        trackedAssetIds.value = assetIds
        state.update { it.filterKeys(assetIds::contains) }
    }

    fun resume() {
        if (isResumed) return
        isResumed = true
        scope.launch {
            trackedAssetIds.collectLatest { assetIds ->
                if (assetIds.isEmpty()) return@collectLatest
                observeQuotes(assetIds)
                    .sample(QUOTE_INTERVAL_MILLIS)
                    .collect { quotes ->
                        state.value = quotes.filterKeys(assetIds::contains)
                    }
            }
        }.saveIn(followJob)
    }

    fun pause() {
        isResumed = false
        followJob.cancel()
        state.value = emptyMap()
    }

    private companion object {
        const val QUOTE_INTERVAL_MILLIS = 300L
    }
}