package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLocks
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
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

internal class VaultTxTracking @Inject constructor(
    private val repository: EarnVaultRepository,
    private val depositLocks: VaultDepositLocks,
) {

    /**
     * Bounded by time, not by attempts: the same flow serves the screen, which cancels it on close,
     * and the background tracker, which runs it to the end.
     */
    fun track(target: VaultTrackTarget): Flow<EarnTxStatus> = flow {
        emit(EarnTxStatus(status = TxInfo.TransactionStatus.Unconfirmed))
        withTimeoutOrNull(TRACK_LIMIT) {
            var transactionId: String? = null
            while (true) {
                val transaction = poll(target, transactionId)
                if (transaction != null) {
                    transactionId = transaction.id
                    if (transaction.status == EarnVaultTransactionStatus.FAILED) depositLocks.release(target.txHash)
                    emit(transaction.toTxStatus(target.currency, target.context))
                    if (transaction.status.isFinal) break
                }
                delay(POLL_INTERVAL)
            }
        }
    }.distinctUntilChanged()

    private suspend fun poll(target: VaultTrackTarget, transactionId: String?) = if (transactionId == null) {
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