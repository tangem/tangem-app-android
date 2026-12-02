package com.tangem.domain.tangempay.repository

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt

interface BankWithdrawAttemptStore {

    suspend fun getAll(userWalletId: UserWalletId): List<BankWithdrawAttempt>

    suspend fun save(userWalletId: UserWalletId, attempt: BankWithdrawAttempt)

    suspend fun remove(userWalletId: UserWalletId, attemptIds: Set<String>)

    suspend fun clear(userWalletId: UserWalletId)
}