package com.tangem.features.polymarket.impl.common.positions

import androidx.annotation.MainThread
import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateListener
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PolymarketPositionsPageRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderPlacement
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

@MainThread
@Suppress("LongParameterList", "TooManyFunctions")
internal class PolymarketEventPositions(
    private val scope: CoroutineScope,
    private val userWalletId: UserWalletId,
    private val repository: PolymarketPositionsRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val updateListener: PredictionPositionsUpdateListener,
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    val state: StateFlow<PolymarketHeldOutcomes>
        field = MutableStateFlow(PolymarketHeldOutcomes())

    private var conditionIds = emptyMap<String, String>()
    private val awaitedFills = mutableMapOf<String, PolymarketAwaitedFill>()
    private val closingSales = mutableSetOf<String>()
    private var expectedOrder: ExpectedOrder? = null
    private var readRevision = updateListener.currentRevision(userWalletId)
    private var isResumed = false
    private var isListed = false
    private var isReading = false
    private var readGeneration = 0
    private var quotedAssetIds = emptySet<String>()
    private val readJob = JobHolder()
    private val quoteJob = JobHolder()

    fun follow(conditionIdsByAssetId: Map<String, String>) {
        if (conditionIdsByAssetId == conditionIds) {
            if (isResumed && !isListed && !isReading) startReading()
            return
        }

        val hasNewOutcomes = conditionIdsByAssetId.any { (assetId, conditionId) ->
            conditionIds[assetId] != conditionId
        }
        conditionIds = conditionIdsByAssetId
        awaitedFills.keys.retainAll(conditionIds.keys)
        updateHeld { it.retainOutcomes(conditionIds.keys) }
        when {
            conditionIds.isEmpty() -> readJob.cancel()
            hasNewOutcomes && isResumed -> startReading()
        }
    }

    fun resume() {
        if (isResumed) return
        isResumed = true
        startReading()
        streamQuotes()
    }

    fun pause() {
        isResumed = false
        readJob.cancel()
        streamQuotes()
    }

    fun expectOrder(assetId: String, side: PredictionOrderSide) {
        expectedOrder = ExpectedOrder(assetId = assetId, side = side)
    }

    fun onOrderPlaced(placement: PolymarketQuickOrderPlacement) {
        val assetId = placement.assetId
        if (assetId !in conditionIds) return

        val fill = PolymarketAwaitedFill(
            side = placement.side,
            sizeBefore = state.value.positions[assetId]?.size ?: BigDecimal.ZERO,
        )
        settle(assetId)
        awaitedFills[assetId] = fill
        when {
            placement.side == PredictionOrderSide.SELL && placement.isPositionClosed -> {
                closingSales += assetId
                updateHeld { it.copy(positions = it.positions - assetId) }
            }
            placement.side == PredictionOrderSide.BUY || !placement.isFillKnown ->
                updateHeld { it.copy(confirming = it.confirming + assetId) }
        }
    }

    private fun startReading() {
        readJob.cancel()
        if (conditionIds.isEmpty()) return

        scope.launch {
            updateListener.revisionFlow(userWalletId).collectLatest { revision ->
                val isAfterOrder = revision != readRevision
                expectedOrder?.let { expected ->
                    expectedOrder = null
                    if (isAfterOrder) onOrderPlaced(expected.toUnconfirmedPlacement())
                }
                read(isAfterOrder = isAfterOrder)
                readRevision = revision
            }
        }.saveIn(readJob)
    }

    private suspend fun read(isAfterOrder: Boolean) {
        val generation = ++readGeneration
        isReading = true
        try {
            readWithRetries(isAfterOrder)
        } finally {
            if (generation == readGeneration) isReading = false
        }
    }

    private suspend fun readWithRetries(isAfterOrder: Boolean) {
        val addresses = withContext(dispatchers.default) { deriveAddresses.stored(userWalletId) }
        if (addresses == null) {
            TangemLogger.e("Event positions: no stored addresses, the positions are not read")
            stopAwaitingFills()
            return
        }

        val heldBefore = state.value.positions.keys
        val reads = if (isAfterOrder) PolymarketConst.POSITION_INDEXING_READS else 1
        repeat(reads) { read ->
            if (read > 0) delay(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS)
            val isLastRead = read == reads - 1
            readList(addresses, keptWhenAbsent = if (isLastRead) emptySet() else heldBefore + awaitedFills.keys)
        }
        awaitFills(addresses)
    }

    private suspend fun readList(addresses: PolymarketAddresses, keptWhenAbsent: Set<String>) {
        val listed = loadOpenPositions(addresses).getOrElse { error ->
            TangemLogger.e("Event positions: open positions failed to load: $error")
            isListed = !error.isRetriedOnPoll()
            return
        }
        isListed = true
        val held = listed.positions
            .filter { it.size.signum() > 0 && conditionIds[it.id.assetId] == it.id.conditionId }
            .associateBy { it.id.assetId }
        val kept = if (listed.isComplete) keptWhenAbsent else conditionIds.keys
        conditionIds.keys.forEach { assetId ->
            apply(
                assetId = assetId,
                answer = held[assetId],
                isKeptWhenAbsent = assetId in kept,
                isListAnswer = true,
            )
        }
    }

    private suspend fun awaitFills(addresses: PolymarketAddresses) {
        repeat(FILL_READS) {
            if (awaitedFills.isEmpty()) return
            delay(FILL_RETRY_MILLIS)
            if (awaitedFills.values.any { fill -> fill.side == PredictionOrderSide.SELL }) {
                readList(addresses, keptWhenAbsent = emptySet())
            }
            awaitedFills.keys.toList().forEach { assetId -> readOutcome(addresses, assetId) }
        }
        stopAwaitingFills()
    }

    private suspend fun readOutcome(addresses: PolymarketAddresses, assetId: String) {
        val conditionId = conditionIds[assetId] ?: return
        val id = PolymarketPositionId(conditionId = conditionId, assetId = assetId)
        withContext(dispatchers.default) { repository.getPosition(addresses = addresses, id = id) }.fold(
            ifLeft = { error -> TangemLogger.e("Event positions: position of $assetId failed to load: $error") },
            ifRight = { answer ->
                val held = answer?.takeIf { it.size.signum() > 0 }
                apply(assetId = assetId, answer = held, isKeptWhenAbsent = false, isListAnswer = false)
            },
        )
    }

    private suspend fun loadOpenPositions(addresses: PolymarketAddresses): Either<PolymarketPositionsError, Listed> {
        val positions = mutableListOf<PolymarketPosition.Open>()
        var request: PolymarketPositionsPageRequest = PolymarketPositionsPageRequest.First(PAGE_SIZE)
        repeat(MAX_PAGES) {
            val page = withContext(dispatchers.default) {
                repository.getOpenPositions(addresses = addresses, request = request)
            }.getOrElse { error -> return error.left() }
            positions += page.positions
            val cursor = page.nextCursor ?: return Listed(positions, isComplete = true).right()
            request = PolymarketPositionsPageRequest.Next(cursor)
        }
        return Listed(positions, isComplete = false).right()
    }

    private fun PolymarketPositionsError.isRetriedOnPoll(): Boolean = when (this) {
        PolymarketPositionsError.Network, PolymarketPositionsError.StaleCursor -> true
        PolymarketPositionsError.WalletNotAuthorized -> false
        is PolymarketPositionsError.Unknown -> httpCode.let { code ->
            code == null || code == HTTP_TOO_MANY_REQUESTS || code >= HTTP_SERVER_ERROR
        }
    }

    private fun apply(
        assetId: String,
        answer: PolymarketPosition.Open?,
        isKeptWhenAbsent: Boolean,
        isListAnswer: Boolean,
    ) {
        val fill = awaitedFills[assetId]
        if (fill != null && !fill.isShownBy(answer)) return
        val isOpenSale = fill?.side == PredictionOrderSide.SELL && assetId !in closingSales
        if (answer == null && isOpenSale && !isListAnswer) return
        if (answer == null && isKeptWhenAbsent) return

        settle(assetId)
        updateHeld { held ->
            val positions = if (answer == null) held.positions - assetId else held.positions + (assetId to answer)
            held.copy(positions = positions)
        }
    }

    private fun settle(assetId: String) {
        awaitedFills.remove(assetId)
        closingSales -= assetId
        updateHeld { it.copy(confirming = it.confirming - assetId) }
    }

    private fun stopAwaitingFills() {
        awaitedFills.clear()
        closingSales.clear()
        updateHeld { it.copy(confirming = emptySet()) }
    }

    private fun updateHeld(transform: (PolymarketHeldOutcomes) -> PolymarketHeldOutcomes) {
        state.update(transform)
        streamQuotes()
    }

    private fun streamQuotes() {
        val held = state.value
        val assetIds = if (isResumed) held.positions.keys + held.confirming else emptySet()
        if (assetIds == quotedAssetIds) return

        quotedAssetIds = assetIds
        quoteJob.cancel()
        state.update { it.copy(bestBids = it.bestBids.filterKeys(assetIds::contains)) }
        if (assetIds.isEmpty()) return

        scope.launch {
            observeQuotes(assetIds).collect { quotes ->
                val bids = quotes.mapNotNull { (assetId, quote) ->
                    quote.bestBid?.takeIf { quote.status == PolymarketLiveQuote.Status.LIVE }?.let { assetId to it }
                }.toMap()
                state.update { it.copy(bestBids = bids) }
            }
        }.saveIn(quoteJob)
    }

    private data class ExpectedOrder(val assetId: String, val side: PredictionOrderSide) {

        fun toUnconfirmedPlacement() = PolymarketQuickOrderPlacement(
            assetId = assetId,
            side = side,
            isFillKnown = false,
            isPositionClosed = false,
        )
    }

    private data class Listed(val positions: List<PolymarketPosition.Open>, val isComplete: Boolean)

    private companion object {
        const val PAGE_SIZE = 30
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val HTTP_SERVER_ERROR = 500
        const val MAX_PAGES = 17
        const val FILL_READS = 40
        const val FILL_RETRY_MILLIS = 3_000L
    }
}