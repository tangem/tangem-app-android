package com.tangem.domain.polymarket.sessionkey

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.interactor.ReconcilePolymarketSessionKeysInteractor
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.newestPerAddress
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private typealias SessionKeyOverviewResult = Either<PolymarketWalletError, PolymarketSessionKeyOverview>

class PolymarketSessionKeyStateService(
    private val reconcile: ReconcilePolymarketSessionKeysInteractor,
    private val scope: CoroutineScope,
    private val clock: Clock,
) {

    private val wallets = ConcurrentHashMap<UserWalletId, WalletState>()

    fun observe(userWalletId: UserWalletId): Flow<SessionKeyOverviewResult> =
        wallets.computeIfAbsent(userWalletId) { WalletState(userWalletId) }.overview

    fun observeRefreshed(userWalletId: UserWalletId): Flow<SessionKeyOverviewResult> = flow {
        val wallet = wallets.computeIfAbsent(userWalletId) { WalletState(userWalletId) }
        val requestedCycle = wallet.startedCycles.get() + 1
        val refreshedCycles = wallet.cycles
            .onSubscription { wallet.refreshes.tryEmit(Unit) }
            .filter { cycle -> cycle.number >= requestedCycle }
        emitAll(refreshedCycles.map { it.overview })
    }.distinctUntilChanged()

    fun refresh(userWalletId: UserWalletId) {
        val refreshes = wallets[userWalletId]?.refreshes
        if (refreshes != null && refreshes.subscriptionCount.value > 0) {
            refreshes.tryEmit(Unit)
            return
        }
        reconcileUnobserved(userWalletId)
    }

    suspend fun refreshAndAwait(userWalletId: UserWalletId, timeout: Duration = REFRESH_AWAIT_TIMEOUT) {
        val wallet = wallets[userWalletId]
        if (wallet == null || wallet.refreshes.subscriptionCount.value == 0) {
            val reconciliation = reconcileUnobserved(userWalletId)
            if (withTimeoutOrNull(timeout) { reconciliation.join() } == null) {
                TangemLogger.i("Polymarket session keys not reconciled within $timeout, moving on")
            }
            return
        }
        val requestedCycle = wallet.startedCycles.get() + 1
        wallet.refreshes.tryEmit(Unit)
        val refreshed = withTimeoutOrNull(timeout) { wallet.cycles.first { it.number >= requestedCycle } }
        if (refreshed == null) TangemLogger.i("Polymarket session keys not refreshed within $timeout, moving on")
    }

    private fun reconcileUnobserved(userWalletId: UserWalletId): Job = scope.launch {
        reconcile(userWalletId).onLeft { error ->
            TangemLogger.e("Polymarket session keys of an unobserved wallet could not be reconciled: $error")
        }
    }

    private inner class WalletState(userWalletId: UserWalletId) {

        val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        val startedCycles = AtomicLong()

        val cycles: SharedFlow<ReconciledCycle> = channelFlow {
            val cycle = ReconcileCycle()
            val requested = Channel<Unit>(Channel.CONFLATED)
            launch(start = CoroutineStart.UNDISPATCHED) {
                refreshes.collect { requested.send(Unit) }
            }
            reconcileLoop(
                userWalletId = userWalletId,
                requested = requested,
                cycle = cycle,
                startedCycles = startedCycles,
            )
                .retryWhen { cause, _ ->
                    if (cause is CancellationException && !currentCoroutineContext().isActive) throw cause
                    val restart = cycle.takeRestart()
                    if (restart == 0) TangemLogger.e("Polymarket session key state loop failed, restarting it", cause)
                    delay(backoffDelay(restart))
                    true
                }
                .collect { send(it) }
        }
            .shareIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(
                    stopTimeoutMillis = STOP_TIMEOUT.inWholeMilliseconds,
                    replayExpirationMillis = 0,
                ),
                replay = 1,
            )

        val overview: Flow<SessionKeyOverviewResult> = cycles.map { it.overview }.distinctUntilChanged()
    }

    private fun reconcileLoop(
        userWalletId: UserWalletId,
        requested: Channel<Unit>,
        cycle: ReconcileCycle,
        startedCycles: AtomicLong,
    ): Flow<ReconciledCycle> = flow {
        var published: SessionKeyOverviewResult? = null
        while (true) {
            val number = startedCycles.incrementAndGet()
            val overview = reconcile(userWalletId)
            if (cycle.accept(overview, now = clock.instant())) published = overview
            published?.let { emit(ReconciledCycle(number, it)) }
            val isPolling = cycle.startWait()
            val isRefreshed = awaitRefresh(requested, timeout = idleTimeout(cycle, isPolling))
            cycle.endWait(isRefreshed = isRefreshed)
        }
    }

    private suspend fun awaitRefresh(requested: Channel<Unit>, timeout: Duration?): Boolean {
        if (timeout == null) {
            requested.receive()
            return true
        }
        return withTimeoutOrNull(timeout) { requested.receive() } != null
    }

    private fun idleTimeout(cycle: ReconcileCycle, isPolling: Boolean): Duration? {
        if (isPolling) return PolymarketSessionKeyRelay.POLL_INTERVAL
        val retry = cycle.takeElapsedChangeRetry() ?: return listOfNotNull(
            timeUntil(cycle.nextChangeAt),
            signersReadRetryDelay(cycle),
        ).minOrNull()
        return backoffDelay(retry)
    }

    private fun signersReadRetryDelay(cycle: ReconcileCycle): Duration? {
        if (!cycle.isSignersReadFailed) return null
        return backoffDelay(attempt = cycle.signersReadRetries, base = SIGNERS_READ_RETRY, cap = MAX_SIGNERS_READ_RETRY)
    }

    private fun timeUntil(moment: Instant?): Duration? {
        moment ?: return null
        val now = clock.instant()
        return (moment.toEpochMilli() - now.toEpochMilli()).milliseconds.coerceAtLeast(Duration.ZERO)
    }

    private fun backoffDelay(
        attempt: Int,
        base: Duration = PolymarketSessionKeyRelay.POLL_INTERVAL,
        cap: Duration = MAX_BACKOFF,
    ): Duration {
        val doublings = attempt.coerceAtMost(MAX_DOUBLINGS)
        return (base * (1 shl doublings)).coerceAtMost(cap)
    }

    private data class ReconciledCycle(val number: Long, val overview: SessionKeyOverviewResult)

    private class ReconcileCycle {

        var nextChangeAt: Instant? = null
            private set

        var isSignersReadFailed = false
            private set

        var signersReadRetries = 0
            private set

        private var isPollingWait = false
        private var isLastSignersReadFailed = false

        private var hasLoaded = false
        private var isSettling = false
        private var isElapsedChangeFailure = false
        private var isFailureLogged = false
        private var polls = 0
        private var elapsedChangeRetries = 0
        private var restarts = 0

        fun accept(overview: SessionKeyOverviewResult, now: Instant): Boolean = overview.fold(
            ifLeft = { error ->
                isLastSignersReadFailed = false
                if (nextChangeAt?.let { it <= now } == true) isElapsedChangeFailure = true
                nextChangeAt = nextChangeAt?.takeIf { it > now }
                if (hasLoaded && !isFailureLogged) {
                    TangemLogger.e("Polymarket session keys could not be refreshed, keeping the last state: $error")
                    isFailureLogged = true
                }
                !hasLoaded
            },
            ifRight = { loaded ->
                hasLoaded = true
                isElapsedChangeFailure = false
                isFailureLogged = false
                elapsedChangeRetries = 0
                restarts = 0
                isSettling = loaded.wallet.sessionKeys.newestPerAddress().any { key -> key.status.isSettling() }
                nextChangeAt = loaded.assessment.nextChangeAt
                isSignersReadFailed = loaded.isSignersReadFailed
                isLastSignersReadFailed = isSignersReadFailed
                if (!isSignersReadFailed) signersReadRetries = 0
                true
            },
        )

        fun startWait(): Boolean {
            if (!isSettling) polls = 0
            val isPolling = isSettling && polls < SETTLE_REFRESHES
            if (isSettling && !isPolling) {
                TangemLogger.i("Polymarket session keys still settling after $polls polls, waiting for a refresh")
            }
            isPollingWait = isPolling
            return isPolling
        }

        fun takeElapsedChangeRetry(): Int? {
            if (!isElapsedChangeFailure) return null
            return elapsedChangeRetries++
        }

        fun takeRestart(): Int = restarts++

        fun endWait(isRefreshed: Boolean) {
            polls = if (isRefreshed) 0 else polls + 1
            if (!isRefreshed && !isPollingWait && isLastSignersReadFailed) signersReadRetries++
        }
    }

    private companion object {
        val STOP_TIMEOUT: Duration = 5.seconds
        val REFRESH_AWAIT_TIMEOUT: Duration = 5.seconds
        const val SETTLE_REFRESHES = 100
        val MAX_BACKOFF: Duration = 1.minutes
        const val MAX_DOUBLINGS = 5
        val SIGNERS_READ_RETRY: Duration = 30.seconds
        val MAX_SIGNERS_READ_RETRY: Duration = 5.minutes
    }
}