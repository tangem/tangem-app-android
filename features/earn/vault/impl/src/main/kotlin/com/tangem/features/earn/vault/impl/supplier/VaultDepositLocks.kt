package com.tangem.features.earn.vault.impl.supplier

import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

/**
 * The backend reports the unit lock of a deposit only once it counts the deposit, minutes after it is sent. Until then
 * the lock a deposit sent from the app starts is kept here, so Withdraw is not offered for units the vault refuses to
 * release. Every deposit keeps its own lock: one that fails on chain must not release the units of another. Process
 * memory is enough: by the next start the backend has counted the deposit
 */
@Singleton
internal class VaultDepositLocks @Inject constructor() {

    val locks: StateFlow<Map<VaultDepositLockKey, Set<VaultDepositLock>>>
        field = MutableStateFlow(emptyMap())

    fun lockDeposit(batch: VerifiedVaultBatch.Deposit, sentAt: Instant, txHash: String) {
        val unitLock = batch.market.unitLock.takeIf(Duration::isPositive) ?: return
        val key = VaultDepositLockKey(batch.market.id, batch.owner)
        val lock = VaultDepositLock(until = sentAt + unitLock, txHash = txHash)
        locks.update { current -> current + (key to current[key].orEmpty() + lock) }
    }

    fun release(txHash: String) {
        locks.update { current ->
            current.mapValues { (_, keyLocks) -> keyLocks.filterTo(mutableSetOf()) { it.txHash != txHash } }
                .filterValues { it.isNotEmpty() }
        }
    }
}

internal data class VaultDepositLockKey(val marketId: EarnVaultMarketId, val address: String)

internal data class VaultDepositLock(val until: Instant, val txHash: String)