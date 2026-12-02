package com.tangem.domain.polymarket

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.sessionkey.PolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.signing.PolymarketRelayerDeadline
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration

class PolymarketDepositWalletLock(
    private val pendingAuthorizations: PolymarketPendingAuthorizationStore,
    private val withdrawals: PredictionWithdrawalStore,
    private val appScope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC(),
) {

    private val holders = ConcurrentHashMap<UserWalletId, MutableStateFlow<Holder?>>()
    private val holds = ConcurrentHashMap<UserWalletId, HoldImpl>()

    /** @param action must not take the lock of the same wallet again: the lock is not reentrant */
    suspend fun <T> withSessionKeyOperation(
        userWalletId: UserWalletId,
        action: suspend Section.() -> T,
    ): Either<Busy, T> {
        val holder = holderOf(userWalletId)
        while (!holder.compareAndSet(expect = null, update = Holder.SESSION_KEY_OPERATION)) {
            holder.first { it == null }
        }
        return holder.releasedAfter {
            runUnlessBusy(
                userWalletId = userWalletId,
                isBatch = false,
                isOwnWithdrawal = false,
                replacing = null,
                action = action,
            )
        }
    }

    suspend fun <T> withBatchOrBusy(
        userWalletId: UserWalletId,
        isOwnWithdrawal: Boolean = false,
        replacing: Busy? = null,
        action: suspend Section.() -> T,
    ): Either<Busy, T> {
        val holder = holderOf(userWalletId)
        while (!holder.compareAndSet(expect = null, update = Holder.BATCH)) {
            when (holder.value) {
                Holder.SESSION_KEY_OPERATION -> return Busy.FAST_TRADING_CHANGE.left()
                Holder.BATCH -> holder.first { it != Holder.BATCH }
                null -> Unit
            }
        }
        return holder.releasedAfter {
            runUnlessBusy(
                userWalletId = userWalletId,
                isBatch = true,
                isOwnWithdrawal = isOwnWithdrawal,
                replacing = replacing,
                action = action,
            )
        }
    }

    fun heldBy(userWalletId: UserWalletId): Busy? = liveHold(userWalletId)?.by

    fun releaseIfHeldBy(userWalletId: UserWalletId, by: Busy) {
        liveHold(userWalletId)?.takeIf { it.by == by }?.let { hold -> holds.remove(userWalletId, hold) }
    }

    suspend fun batchRefusal(userWalletId: UserWalletId, replacing: Busy? = null): Busy? =
        Busy.FAST_TRADING_CHANGE.takeIf { holders[userWalletId]?.value == Holder.SESSION_KEY_OPERATION }
            ?: refusal(userWalletId = userWalletId, isBatch = true, isOwnWithdrawal = false, replacing = replacing)

    private suspend fun <T> runUnlessBusy(
        userWalletId: UserWalletId,
        isBatch: Boolean,
        isOwnWithdrawal: Boolean,
        replacing: Busy?,
        action: suspend Section.() -> T,
    ): Either<Busy, T> {
        val busy = refusal(
            userWalletId = userWalletId,
            isBatch = isBatch,
            isOwnWithdrawal = isOwnWithdrawal,
            replacing = replacing,
        )
        if (busy != null) return busy.left()
        val section = SectionImpl(userWalletId, replacing)
        return try {
            section.action().right()
        } finally {
            section.isOpen = false
        }
    }

    private suspend fun refusal(
        userWalletId: UserWalletId,
        isBatch: Boolean,
        isOwnWithdrawal: Boolean,
        replacing: Busy?,
    ): Busy? = heldBy(userWalletId)?.takeIf { it != replacing }
        ?: Busy.FAST_TRADING_CHANGE.takeIf { isBatch && isAuthorizationPending(userWalletId) }
        ?: Busy.WITHDRAWAL.takeIf { !isOwnWithdrawal && isWithdrawalHolding(userWalletId) }

    private suspend fun isAuthorizationPending(userWalletId: UserWalletId): Boolean =
        pendingAuthorizations.get(userWalletId).fold(
            ifLeft = { true },
            ifRight = { pending -> pending?.isInFlight(clock.millis()) == true },
        )

    private suspend fun isWithdrawalHolding(userWalletId: UserWalletId): Boolean =
        runSuspendCatching { withdrawals.get(userWalletId) }.fold(
            onSuccess = { record -> record?.holdsWallet(clock.millis()) == true },
            onFailure = { cause ->
                TangemLogger.e("The withdrawal record was not read, the deposit wallet stays busy", cause)
                true
            },
        )

    private fun liveHold(userWalletId: UserWalletId): HoldImpl? {
        val hold = holds[userWalletId] ?: return null
        if (hold.isLive()) return hold
        holds.remove(userWalletId, hold)
        return null
    }

    private fun holderOf(userWalletId: UserWalletId): MutableStateFlow<Holder?> =
        holders.getOrPut(userWalletId) { MutableStateFlow(null) }

    private suspend fun <T> MutableStateFlow<Holder?>.releasedAfter(action: suspend () -> T): T = try {
        action()
    } finally {
        value = null
    }

    interface Section {
        fun hold(by: Busy, deadline: String): Hold
    }

    interface Hold {
        fun release()

        fun releaseWhen(pollEvery: Duration, isSettled: suspend () -> Boolean)
    }

    enum class Busy { FAST_TRADING_CHANGE, WITHDRAWAL, CLAIM, APPROVALS }

    private inner class SectionImpl(
        private val userWalletId: UserWalletId,
        private val replacing: Busy?,
    ) : Section {

        @Volatile
        var isOpen = true

        override fun hold(by: Busy, deadline: String): Hold {
            check(isOpen) { "The deposit wallet section has ended" }
            val predecessor = liveHold(userWalletId)?.takeIf { it.by == replacing }
            val held = listOfNotNull(deadline, predecessor?.deadline).maxBy { it.toLongOrNull() ?: Long.MIN_VALUE }
            return HoldImpl(userWalletId = userWalletId, by = by, deadline = held, predecessor = predecessor)
                .also { holds[userWalletId] = it }
        }
    }

    private inner class HoldImpl(
        private val userWalletId: UserWalletId,
        val by: Busy,
        val deadline: String,
        private val predecessor: HoldImpl?,
    ) : Hold {

        fun isLive(): Boolean = !PolymarketRelayerDeadline.isExpired(deadline = deadline, nowMillis = clock.millis())

        override fun release() {
            if (predecessor?.isLive() == true) {
                holds.replace(userWalletId, this, predecessor)
            } else {
                holds.remove(userWalletId, this)
            }
        }

        override fun releaseWhen(pollEvery: Duration, isSettled: suspend () -> Boolean) {
            require(pollEvery.isPositive())
            appScope.launch {
                while (holds[userWalletId] === this@HoldImpl && isLive()) {
                    if (runSuspendCatching { isSettled() }.getOrDefault(false)) {
                        holds.remove(userWalletId, this@HoldImpl)
                        return@launch
                    }
                    delay(pollEvery)
                }
            }
        }
    }

    private enum class Holder { SESSION_KEY_OPERATION, BATCH }
}