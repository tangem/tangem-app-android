package com.tangem.features.polymarket.impl.crypto.model

import androidx.annotation.MainThread
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateListener
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.features.polymarket.impl.common.PolymarketConst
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

    private suspend fun read(target: Followed, isAfterOrder: Boolean) {
        val addresses = withContext(dispatchers.default) { deriveAddresses.stored(userWalletId) }
        if (addresses == null) {
            TangemLogger.e("Crypto event: no stored addresses, the positions are not read")
            return
        }

        val heldBefore = held.value.keys
        val reads = if (isAfterOrder) PolymarketConst.POSITION_INDEXING_READS else 1
        repeat(reads) { read ->
            if (read > 0) delay(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS)
            val isLastRead = read == reads - 1
            readOnce(target, addresses, keptWhenAbsent = if (isLastRead) emptySet() else heldBefore)
        }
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
                        position != null -> held.update { it + (assetId to position) }
                        assetId !in keptWhenAbsent -> held.update { it - assetId }
                    }
                },
            )
        }
    }

    private fun PolymarketMarket.toFollowed(): Followed? {
        val conditionId = conditionId ?: return null
        val assetIds = outcomes.map { it.assetId }.filter(String::isNotBlank)
        return Followed(conditionId = conditionId, assetIds = assetIds).takeIf { assetIds.isNotEmpty() }
    }

    private data class Followed(val conditionId: String, val assetIds: List<String>)
}