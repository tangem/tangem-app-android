package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateListener
import com.tangem.domain.polymarket.model.PolymarketPositionsCount
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM.Subtitle
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM.Value
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

internal class PolymarketMyPredictionsLoader @Inject constructor(
    private val repository: PolymarketPositionsRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val updateListener: PredictionPositionsUpdateListener,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    val state: StateFlow<PolymarketMyPredictionsRowUM>
        field = MutableStateFlow(PolymarketMyPredictionsRowUM())

    private var pollingJob: Job? = null
    private var currentFirstRead: Deferred<Unit>? = null
    private var invalidationJob: Job? = null
    private var isResumed = false
    private var appliedRevision = 0L
    private var indexingRetry = INDEXING_RETRY_INTERVALS.size

    fun resume(scope: CoroutineScope, userWalletId: UserWalletId) {
        isResumed = true
        invalidationJob?.cancel()
        applyRevision(updateListener.currentRevision(userWalletId))
        restartPolling(scope = scope, userWalletId = userWalletId)
        invalidationJob = scope.launch {
            updateListener.revisionFlow(userWalletId).collect { revision ->
                if (revision == appliedRevision) return@collect
                applyRevision(revision)
                restartPolling(scope = scope, userWalletId = userWalletId)
            }
        }
    }

    suspend fun refresh(scope: CoroutineScope, userWalletId: UserWalletId) {
        if (!isResumed) return
        var pending: Deferred<Unit>? = restartPolling(scope = scope, userWalletId = userWalletId)
        while (pending != null) {
            try {
                pending.await()
                return
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
                val replacement = currentFirstRead
                pending = if (isResumed && replacement != null && replacement !== pending) replacement else null
            }
        }
    }

    fun pause() {
        isResumed = false
        pollingJob?.cancel()
        pollingJob = null
        currentFirstRead = null
        invalidationJob?.cancel()
        invalidationJob = null
    }

    private fun applyRevision(revision: Long) {
        if (revision == appliedRevision) return
        appliedRevision = revision
        indexingRetry = 0
    }

    private fun restartPolling(scope: CoroutineScope, userWalletId: UserWalletId): Deferred<Unit> {
        pollingJob?.cancel()
        val firstRead = CompletableDeferred<Unit>()
        currentFirstRead = firstRead
        val job = scope.launch(start = CoroutineStart.LAZY) {
            while (true) {
                load(userWalletId)
                firstRead.complete(Unit)
                val indexingDelay = INDEXING_RETRY_INTERVALS.getOrNull(indexingRetry)
                if (indexingDelay != null) indexingRetry++
                delay(indexingDelay ?: POLL_INTERVAL)
            }
        }
        pollingJob = job
        job.invokeOnCompletion { firstRead.cancel() }
        job.start()
        return firstRead
    }

    private suspend fun load(userWalletId: UserWalletId) {
        val result = withContext(dispatchers.default) {
            val addresses = deriveAddresses.stored(userWalletId) ?: return@withContext null
            coroutineScope {
                val count = async { repository.getPositionsCount(addresses) }
                val value = async { repository.getPositionsValue(addresses) }
                count.await() to value.await()
            }
        }
        currentCoroutineContext().ensureActive()
        if (result == null) {
            TangemLogger.e("Failed to refresh Polymarket predictions summary: Stored addresses unavailable")
            markUnavailableIfUnloaded()
            return
        }
        val (countResult, valueResult) = result
        state.update { current ->
            val nextSubtitle = countResult.fold(
                ifLeft = { error ->
                    TangemLogger.e("Failed to refresh Polymarket positions count: $error")
                    keepSubtitleOrUnavailable(current.subtitle)
                },
                ifRight = { count -> count.toSubtitle() },
            )
            val nextValue = valueResult.fold(
                ifLeft = { error ->
                    TangemLogger.e("Failed to refresh Polymarket positions value: $error")
                    keepValueOrUnavailable(current.value)
                },
                ifRight = { amount -> Value.Amount(amount.formatPolymarketMoney()) },
            )
            current.copy(subtitle = nextSubtitle, value = nextValue)
        }
    }

    private fun markUnavailableIfUnloaded() {
        state.update { current ->
            current.copy(
                subtitle = keepSubtitleOrUnavailable(current.subtitle),
                value = keepValueOrUnavailable(current.value),
            )
        }
    }

    private fun keepSubtitleOrUnavailable(current: Subtitle): Subtitle = when (current) {
        is Subtitle.Empty,
        is Subtitle.Counts,
        -> current
        Subtitle.Loading,
        Subtitle.Unavailable,
        -> Subtitle.Unavailable
    }

    private fun keepValueOrUnavailable(current: Value): Value = when (current) {
        is Value.Amount -> current
        Value.Loading,
        Value.Unavailable,
        -> Value.Unavailable
    }

    private companion object {
        val POLL_INTERVAL = 20.seconds
        // Successful reads can still return pre-trade counts while the backend indexes a fill or claim.
        val INDEXING_RETRY_INTERVALS = listOf(2.seconds, 4.seconds, 8.seconds, 16.seconds)
    }
}

internal fun PolymarketPositionsCount.toSubtitle(): Subtitle = when {
    active > 0 && resolved > 0 -> Subtitle.Counts(
        active = if (hasMore) "$active+" else active.toString(),
        resolved = resolved.toString(),
    )
    active > 0 -> Subtitle.Counts(
        active = if (hasMore) "$active+" else active.toString(),
        resolved = null,
    )
    resolved > 0 -> Subtitle.Counts(
        active = null,
        resolved = if (hasMore) "$resolved+" else resolved.toString(),
    )
    else -> Subtitle.Empty
}