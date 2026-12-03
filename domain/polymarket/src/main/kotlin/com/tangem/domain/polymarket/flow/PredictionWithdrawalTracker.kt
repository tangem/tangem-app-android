package com.tangem.domain.polymarket.flow

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.interactor.PredictionWithdrawalFailure
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.model.PredictionWithdrawalTrackingConfig
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawalStateUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PredictionWithdrawalTracker(
    private val store: PredictionWithdrawalStore,
    private val submitInteractor: SubmitPredictionWithdrawalInteractor,
    private val getState: GetPredictionWithdrawalStateUseCase,
    private val config: PredictionWithdrawalTrackingConfig,
    private val appScope: AppCoroutineScope,
) {

    private val loops = mutableMapOf<UserWalletId, Job>()

    @Synchronized
    fun track(userWalletId: UserWalletId) {
        if (loops[userWalletId]?.isActive == true) return
        loops[userWalletId] = appScope.launch { run(userWalletId) }
    }

    private suspend fun run(userWalletId: UserWalletId) {
        do {
            val shouldReread = when (val step = awaitTransactionId(userWalletId)) {
                null -> false
                Step.Reread -> true
                is Step.Poll -> poll(userWalletId = userWalletId, tracked = step)
            }
        } while (shouldReread)
    }

    private suspend fun awaitTransactionId(userWalletId: UserWalletId): Step? {
        repeat(config.maxAttempts) { attempt ->
            if (attempt > 0) delay(config.interval)
            val record = readRecord(userWalletId) ?: return null
            record.transactionId?.let { return Step.Poll(batch = record.batch, transactionId = it) }
            val resent = submitInteractor.resend(userWalletId = userWalletId, walletId = userWalletId.stringValue)
            if (!resent.isRetryable()) {
                return resent.fold(
                    ifLeft = { failure ->
                        TangemLogger.e("The recorded withdrawal could not be resent: $failure")
                        null
                    },
                    ifRight = { receipt ->
                        if (release(userWalletId, record.batch, receipt)) {
                            Step.Reread
                        } else {
                            Step.Poll(batch = record.batch, transactionId = receipt.transactionId)
                        }
                    },
                )
            }
            TangemLogger.i("The recorded withdrawal is not settled yet, retrying: ${resent.leftOrNull()}")
        }
        TangemLogger.e("The recorded withdrawal was not resent: the wallet stayed busy or the resend unconfirmed")
        return null
    }

    private fun Either<PredictionWithdrawalFailure, *>.isRetryable(): Boolean = when (leftOrNull()) {
        is PredictionWithdrawalFailure.WalletBusy,
        PredictionWithdrawalFailure.Unconfirmed,
        -> true
        else -> false
    }

    private suspend fun readRecord(userWalletId: UserWalletId): PredictionWithdrawalRecord? =
        runSuspendCatching { store.get(userWalletId) }.getOrElse { cause ->
            TangemLogger.e("The stored withdrawal could not be read", cause)
            null
        }

    private suspend fun poll(userWalletId: UserWalletId, tracked: Step.Poll): Boolean {
        val transactionId = tracked.transactionId
        repeat(config.maxAttempts) {
            delay(config.interval)
            val stored = readRecord(userWalletId) ?: return false
            if (stored.batch != tracked.batch) {
                TangemLogger.i("Withdrawal $transactionId was replaced by a new batch, tracking the new one")
                return true
            }
            getState(walletId = userWalletId.stringValue, transactionId = transactionId).fold(
                ifLeft = { error ->
                    if (error.stopsTracking(transactionId)) {
                        forget(userWalletId, tracked.batch)
                        return false
                    }
                },
                ifRight = { receipt -> if (release(userWalletId, tracked.batch, receipt)) return true },
            )
        }
        TangemLogger.e("Withdrawal $transactionId is still in progress after ${config.maxAttempts} polls")
        return false
    }

    /** @return true when [receipt] is terminal and the record has been released, so polling must stop */
    private suspend fun release(
        userWalletId: UserWalletId,
        batch: PredictionWithdrawalBatch,
        receipt: PredictionWithdrawalReceipt,
    ): Boolean {
        if (!receipt.state.isTerminal) return false
        TangemLogger.i("Withdrawal ${receipt.transactionId} reached ${receipt.state}")
        return runSuspendCatching { store.clearBatch(userWalletId, batch) }
            .onFailure { TangemLogger.e("The finished withdrawal record could not be cleared", it) }
            .isSuccess
    }

    private suspend fun forget(userWalletId: UserWalletId, batch: PredictionWithdrawalBatch) {
        runSuspendCatching { store.clearBatch(userWalletId, batch) }
            .onFailure { TangemLogger.e("The withdrawal the backend refused to report on could not be cleared", it) }
    }

    private fun PredictionWithdrawError.stopsTracking(transactionId: String): Boolean {
        val shouldStop = when (this) {
            is PredictionWithdrawError.NonceTaken,
            is PredictionWithdrawError.Conflict,
            is PredictionWithdrawError.RelayerRejected,
            is PredictionWithdrawError.InvalidRequest,
            is PredictionWithdrawError.ForeignDepositWallet,
            PredictionWithdrawError.NotFound,
            -> true
            PredictionWithdrawError.RelayerUnavailable,
            PredictionWithdrawError.Network,
            PredictionWithdrawError.NoConnection,
            PredictionWithdrawError.Unauthorized,
            PredictionWithdrawError.WalletNotAuthorized,
            is PredictionWithdrawError.Unexpected,
            -> false
        }
        if (shouldStop) {
            TangemLogger.e("Polling withdrawal $transactionId failed: $this, giving up")
        } else {
            TangemLogger.d("Polling withdrawal $transactionId failed: $this, retrying")
        }
        return shouldStop
    }

    private sealed interface Step {

        data class Poll(val batch: PredictionWithdrawalBatch, val transactionId: String) : Step

        data object Reread : Step
    }
}