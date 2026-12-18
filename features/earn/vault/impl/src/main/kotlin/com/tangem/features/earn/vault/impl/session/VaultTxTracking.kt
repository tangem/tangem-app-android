package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLocks
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal data class VaultTrackTarget(
    val networkId: String,
    val address: String,
    val vaultId: String,
    val txHash: String,
    val currency: CryptoCurrency,
    val context: VaultTxContext,
)

@Singleton
internal class VaultTxTracking @Inject constructor(
    private val repository: EarnVaultRepository,
    private val depositLocks: VaultDepositLocks,
    private val appScope: AppCoroutineScope,
) {

    private val pollsMutex = Mutex()
    private val polls = mutableMapOf<VaultPollKey, SharedPoll>()

    /**
     * Bounded by time, not by attempts: the same flow serves the screen, which cancels it on close,
     * and the background tracker, which runs it to the end.
     */
    fun track(target: VaultTrackTarget): Flow<EarnTxStatus> = flow {
        emit(EarnTxStatus(status = TxInfo.TransactionStatus.Unconfirmed))
        withTimeoutOrNull(TRACK_LIMIT) {
            sharedPoll(target)
                .transformWhile { transaction ->
                    emit(transaction.toTxStatus(target.currency, target.context))
                    !transaction.status.isFinal
                }
                .collect(::emit)
        }
    }.distinctUntilChanged()

    /**
     * The result screen and the background tracker follow the same transaction at once, each from its own session:
     * one series of requests serves both, and the last follower to leave stops it
     */
    private fun sharedPoll(target: VaultTrackTarget): Flow<EarnVaultTransaction> = flow {
        val key = VaultPollKey(target)
        val shared = pollsMutex.withLock {
            polls.getOrPut(key) { startPoll(target) }.also { it.followers++ }
        }
        try {
            emitAll(shared.latest.filterNotNull())
        } finally {
            withContext(NonCancellable) {
                pollsMutex.withLock {
                    if (--shared.followers == 0) {
                        shared.job.cancel()
                        polls.remove(key)
                    }
                }
            }
        }
    }

    private fun startPoll(target: VaultTrackTarget): SharedPoll {
        val latest = MutableStateFlow<EarnVaultTransaction?>(null)
        val job = appScope.launch { poll(target).collect { latest.value = it } }
        return SharedPoll(latest = latest, job = job)
    }

    private fun poll(target: VaultTrackTarget): Flow<EarnVaultTransaction> = flow {
        var transactionId: String? = null
        while (true) {
            val transaction = request(target, transactionId)
            if (transaction != null) {
                transactionId = transaction.id
                if (transaction.status == EarnVaultTransactionStatus.FAILED) depositLocks.release(target.txHash)
                emit(transaction)
                if (transaction.status.isFinal) break
            }
            delay(POLL_INTERVAL)
        }
    }

    private suspend fun request(target: VaultTrackTarget, transactionId: String?) = if (transactionId == null) {
        repository.findTransaction(
            networkId = target.networkId,
            address = target.address,
            vaultId = target.vaultId,
            txHash = target.txHash,
        )
    } else {
        repository.getTransaction(transactionId)
    }.logFailure().getOrNull()

    private fun <T> Either<EarnVaultError, T>.logFailure(): Either<EarnVaultError, T> =
        onLeft { TangemLogger.e("Vault transaction poll failed: $it") }

    private companion object {
        val POLL_INTERVAL = 5.seconds
        val TRACK_LIMIT = 30.minutes
    }
}

/** The backend matches hashes ignoring case */
private data class VaultPollKey(val networkId: String, val vaultId: String, val txHash: String) {
    constructor(target: VaultTrackTarget) : this(target.networkId, target.vaultId, target.txHash.lowercase())
}

private class SharedPoll(val latest: StateFlow<EarnVaultTransaction?>, val job: Job) {
    var followers = 0
}