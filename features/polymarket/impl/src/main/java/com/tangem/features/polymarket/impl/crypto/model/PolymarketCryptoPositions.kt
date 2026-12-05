package com.tangem.features.polymarket.impl.crypto.model

import androidx.annotation.MainThread
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateListener
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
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

/**
 * The user's positions in the market on the crypto Up/Down screen. After an order they are read repeatedly: until
 * the backend has indexed the fill it answers with the positions as they were, or with none for the traded outcome.
 */
@MainThread
internal class PolymarketCryptoPositions(
    private val scope: CoroutineScope,
    private val userWalletId: UserWalletId,
    private val repository: PolymarketPositionsRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val updateListener: PredictionPositionsUpdateListener,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    /** Held positions by the asset id of their outcome. */
    val held: StateFlow<Map<String, PolymarketPosition.Open>>
        field = MutableStateFlow(emptyMap<String, PolymarketPosition.Open>())

    /** Outcomes bought from this screen whose position does not show the purchase yet. */
    val confirming: StateFlow<Set<String>>
        field = MutableStateFlow(emptySet<String>())

    private val awaitedFills = mutableMapOf<String, AwaitedFill>()
    private var followed: Followed? = null
    private var readRevision = updateListener.currentRevision(userWalletId)
    private val job = JobHolder()

    /** A market that is already followed is left alone, so this can be called on every change of the screen. */
    fun follow(market: PolymarketMarket?) {
        val target = market?.toFollowed()
        if (target == followed && (target == null || job.isActive)) return

        job.cancel()
        if (target != followed) {
            followed = target
            held.value = emptyMap()
            stopAwaitingFills()
        }
        target ?: return

        scope.launch {
            updateListener.revisionFlow(userWalletId).collectLatest { revision ->
                read(target = target, isAfterOrder = revision != readRevision)
                readRevision = revision
            }
        }.saveIn(job)
    }

    fun stop() {
        job.cancel()
    }

    /**
     * An order of this screen went out, and the revision has moved for it: the outcome's position is read until it
     * shows the fill. Meanwhile a purchase is [confirming], unless it may never fill and a position is there to cash
     * out; a closing sale hides it at once.
     */
    fun onOrderPlaced(placement: PolymarketQuickOrderPlacement) {
        val assetId = placement.assetId
        if (followed?.assetIds?.contains(assetId) != true) return

        val fill = AwaitedFill(side = placement.side, sizeBefore = held.value[assetId]?.size ?: BigDecimal.ZERO)
        settle(assetId)
        when (placement.side) {
            PredictionOrderSide.BUY -> {
                awaitedFills[assetId] = fill
                if (placement.isFillKnown || fill.sizeBefore.signum() == 0) confirming.update { it + assetId }
            }
            PredictionOrderSide.SELL -> {
                if (!placement.isFillKnown || placement.isPositionClosed) awaitedFills[assetId] = fill
                if (placement.isPositionClosed) held.update { it - assetId }
            }
        }
    }

    private suspend fun read(target: Followed, isAfterOrder: Boolean) {
        val addresses = withContext(dispatchers.default) { deriveAddresses.stored(userWalletId) }
        if (addresses == null) {
            TangemLogger.e("Crypto event: no stored addresses, the positions are not read")
            stopAwaitingFills()
            return
        }

        val heldBefore = held.value.keys
        val reads = if (isAfterOrder) PolymarketConst.POSITION_INDEXING_READS else 1
        repeat(reads) { read ->
            if (read > 0) delay(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS)
            val isLastRead = read == reads - 1
            val keptWhenAbsent = if (isLastRead) emptySet() else heldBefore + awaitedFills.keys
            readOnce(target, addresses, keptWhenAbsent = keptWhenAbsent)
        }
        awaitFills(target, addresses)
    }

    /** The backend can take longer to index an order than the usual reads last; the last answer is taken as it is. */
    private suspend fun awaitFills(target: Followed, addresses: PolymarketAddresses) {
        repeat(FILL_READS) { read ->
            if (awaitedFills.isEmpty()) return
            delay(FILL_RETRY_MILLIS)
            if (read == FILL_READS - 1) stopAwaitingFills()
            readOnce(target, addresses, keptWhenAbsent = emptySet())
        }
    }

    private fun stopAwaitingFills() {
        awaitedFills.clear()
        confirming.value = emptySet()
    }

    /** @param keptWhenAbsent outcomes whose position stays when the backend answers with none: it may be indexing */
    private suspend fun readOnce(target: Followed, addresses: PolymarketAddresses, keptWhenAbsent: Set<String>) {
        for (assetId in target.assetIds) {
            val id = PolymarketPositionId(conditionId = target.conditionId, assetId = assetId)
            withContext(dispatchers.default) { repository.getPosition(addresses = addresses, id = id) }.fold(
                ifLeft = { error -> TangemLogger.e("Crypto event: position of $assetId failed to load: $error") },
                ifRight = { answer ->
                    val position = answer?.takeIf { it.size.signum() > 0 }
                    when {
                        awaitedFills[assetId]?.isShownBy(position) == false -> Unit
                        position != null -> {
                            settle(assetId)
                            held.update { it + (assetId to position) }
                        }
                        assetId !in keptWhenAbsent -> {
                            settle(assetId)
                            held.update { it - assetId }
                        }
                    }
                },
            )
        }
    }

    private fun settle(assetId: String) {
        awaitedFills.remove(assetId)
        confirming.update { it - assetId }
    }

    private fun PolymarketMarket.toFollowed(): Followed? {
        val conditionId = conditionId ?: return null
        val assetIds = outcomes.map { it.assetId }.filter(String::isNotBlank)
        return Followed(conditionId = conditionId, assetIds = assetIds).takeIf { assetIds.isNotEmpty() }
    }

    private data class Followed(val conditionId: String, val assetIds: List<String>)

    /** @property sizeBefore what was held when the order went out: an answer of that size is not of the fill */
    private data class AwaitedFill(val side: PredictionOrderSide, val sizeBefore: BigDecimal) {

        fun isShownBy(position: PolymarketPosition.Open?): Boolean {
            val size = position?.size ?: BigDecimal.ZERO
            return when (side) {
                PredictionOrderSide.BUY -> size > sizeBefore
                PredictionOrderSide.SELL -> size < sizeBefore
            }
        }
    }

    private companion object {
        const val FILL_READS = 40
        const val FILL_RETRY_MILLIS = 3_000L
    }
}