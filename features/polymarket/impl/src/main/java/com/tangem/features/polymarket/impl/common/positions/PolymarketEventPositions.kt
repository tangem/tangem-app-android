package com.tangem.features.polymarket.impl.common.positions

import androidx.annotation.MainThread
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.usecase.ObservePolymarketHeldPositionsUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderPlacement
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@MainThread
@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketEventPositions(
    private val scope: CoroutineScope,
    private val userWalletId: UserWalletId,
    private val observeHeldPositions: ObservePolymarketHeldPositionsUseCase,
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase,
) {

    val state: StateFlow<PolymarketHeldOutcomes>
        field = MutableStateFlow(PolymarketHeldOutcomes())

    private val conditionIds = MutableStateFlow(emptyMap<String, String>())
    private var isResumed = false
    private val followJob = JobHolder()

    fun follow(conditionIdsByAssetId: Map<String, String>) {
        conditionIds.value = conditionIdsByAssetId
        state.update { it.retainOutcomes(conditionIdsByAssetId.keys) }
    }

    fun resume() {
        if (isResumed) return
        isResumed = true
        scope.launch {
            launch { conditionIds.flatMapLatest(::observeHeld).collect(::showHeld) }
            launch { streamBestBids() }
        }.saveIn(followJob)
    }

    fun pause() {
        isResumed = false
        followJob.cancel()
        state.update { it.copy(bestBids = emptyMap()) }
    }

    @Suppress("UnusedParameter", "EmptyFunctionBlock")
    fun expectOrder(assetId: String, side: PredictionOrderSide) {}

    @Suppress("UnusedParameter", "EmptyFunctionBlock")
    fun onOrderPlaced(placement: PolymarketQuickOrderPlacement) {}

    private fun observeHeld(conditionIdsByAssetId: Map<String, String>): Flow<PolymarketHeldOutcomes> {
        if (conditionIdsByAssetId.isEmpty()) return flowOf(PolymarketHeldOutcomes())

        return observeHeldPositions(userWalletId, conditionIdsByAssetId.values.toSet())
            .map { held -> held.toOutcomes(conditionIdsByAssetId) }
    }

    private fun showHeld(held: PolymarketHeldOutcomes) {
        state.update { current -> held.copy(bestBids = current.bestBids.filterKeys(held.quotedAssetIds::contains)) }
    }

    private suspend fun streamBestBids() {
        state.map { it.quotedAssetIds }.distinctUntilChanged().collectLatest { assetIds ->
            if (assetIds.isEmpty()) return@collectLatest
            observeQuotes(assetIds).collect { quotes ->
                val bids = quotes.mapNotNull { (assetId, quote) ->
                    quote.bestBid?.takeIf { quote.status == PolymarketLiveQuote.Status.LIVE }?.let { assetId to it }
                }.toMap()
                state.update { it.copy(bestBids = bids) }
            }
        }
    }

    private fun PolymarketHeldPositions.toOutcomes(conditionIdsByAssetId: Map<String, String>) = PolymarketHeldOutcomes(
        positions = shares.values
            .filter { conditionIdsByAssetId[it.id.assetId] == it.id.conditionId }
            .associateBy { it.id.assetId },
        confirming = pendingIds
            .filter { conditionIdsByAssetId[it.assetId] == it.conditionId }
            .mapTo(mutableSetOf()) { it.assetId },
    )
}