package com.tangem.features.tangempay.withdraw.bank.preview.completion

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.repository.BankWithdrawAttemptStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class FakeBankWithdrawAttemptStore : BankWithdrawAttemptStore {

    val attempts = mutableListOf<BankWithdrawAttempt>()

    var readFailure: Throwable? = null

    var writeFailure: Throwable? = null

    fun reset() {
        attempts.clear()
        readFailure = null
        writeFailure = null
    }

    override suspend fun getAll(userWalletId: UserWalletId): List<BankWithdrawAttempt> {
        currentCoroutineContext().ensureActive()
        readFailure?.let { throw it }
        return attempts.toList()
    }

    override suspend fun save(userWalletId: UserWalletId, attempt: BankWithdrawAttempt) {
        currentCoroutineContext().ensureActive()
        writeFailure?.let { throw it }
        attempts.removeAll { it.id == attempt.id }
        attempts += attempt
    }

    override suspend fun remove(userWalletId: UserWalletId, attemptIds: Set<String>) {
        currentCoroutineContext().ensureActive()
        writeFailure?.let { throw it }
        attempts.removeAll { it.id in attemptIds }
    }

    override suspend fun clear(userWalletId: UserWalletId) {
        attempts.clear()
    }
}