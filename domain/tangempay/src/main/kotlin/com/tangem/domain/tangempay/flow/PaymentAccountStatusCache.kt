package com.tangem.domain.tangempay.flow

import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWalletId

interface PaymentAccountStatusCache {
    suspend fun getSyncOrNull(userWalletId: UserWalletId): AccountStatus.Payment?

    /**
     * Customer id of the wallet's payment account as last persisted. Survives transient statuses
     * (loading, not synced, exposed device) and app restarts; `null` when it has never been known.
     */
    suspend fun getPersistedCustomerId(userWalletId: UserWalletId): String?
}