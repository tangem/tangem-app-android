package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketHeldPositionsStore
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateListener
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.positions.applying
import com.tangem.domain.polymarket.positions.expired
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import kotlin.time.Duration.Companion.seconds

class ObservePolymarketHeldPositionsUseCase(
    private val store: PolymarketHeldPositionsStore,
    private val repository: PolymarketPositionsRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val updateListener: PredictionPositionsUpdateListener,
    private val dispatchers: CoroutineDispatcherProvider,
    private val clock: Clock = Clock.systemUTC(),
) {

    operator fun invoke(userWalletId: UserWalletId, conditionIds: Set<String>): Flow<PolymarketHeldPositions> =
        channelFlow {
            if (conditionIds.isNotEmpty()) {
                launch {
                    updateListener.revisionFlow(userWalletId).collectLatest {
                        refresh(userWalletId = userWalletId, conditionIds = conditionIds)
                    }
                }
            }
            store.observe(userWalletId)
                .map { it.expired(now = clock.instant()).restrictedTo(conditionIds) }
                .distinctUntilChanged()
                .collect(::send)
        }

    private suspend fun refresh(userWalletId: UserWalletId, conditionIds: Set<String>) {
        val addresses = withContext(dispatchers.default) { deriveAddresses.stored(userWalletId) }
        if (addresses == null) {
            TangemLogger.e("Held positions: no stored addresses, the shares are not read")
            return
        }

        expire(userWalletId)
        read(addresses = addresses, conditionIds = conditionIds, attempts = READ_ATTEMPTS)
        while (store.get(userWalletId).isAwaiting(conditionIds)) {
            delay(AWAITING_READ_INTERVAL)
            expire(userWalletId)
            read(addresses = addresses, conditionIds = conditionIds, attempts = 1)
        }
    }

    private fun expire(userWalletId: UserWalletId) {
        store.updateExisting(userWalletId) { it.expired(now = clock.instant()) }
    }

    private suspend fun read(addresses: PolymarketAddresses, conditionIds: Set<String>, attempts: Int) {
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(READ_RETRY_INTERVAL * attempt)
            val result = repository.getHeldShares(addresses = addresses, conditionIds = conditionIds)
                .onRight { snapshot -> store.update(addresses.userWalletId) { it.applying(snapshot, conditionIds) } }
            val error = result.leftOrNull() ?: return
            TangemLogger.e("Held positions: shares of ${conditionIds.size} markets failed to load: $error")
            if (!error.isRetryable()) return
        }
    }

    private fun PolymarketPositionsError.isRetryable(): Boolean = when (this) {
        PolymarketPositionsError.Network -> true
        PolymarketPositionsError.StaleCursor,
        PolymarketPositionsError.WalletNotAuthorized,
        -> false
        is PolymarketPositionsError.Unknown -> httpCode == null ||
            httpCode == HTTP_TOO_MANY_REQUESTS ||
            httpCode >= HTTP_SERVER_ERROR
    }

    private companion object {
        const val READ_ATTEMPTS = 3
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val HTTP_SERVER_ERROR = 500
        val READ_RETRY_INTERVAL = 2.seconds
        val AWAITING_READ_INTERVAL = 3.seconds
    }
}