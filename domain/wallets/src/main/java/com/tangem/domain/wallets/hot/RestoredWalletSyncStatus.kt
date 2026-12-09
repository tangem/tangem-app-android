package com.tangem.domain.wallets.hot

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow

interface RestoredWalletSyncStatus {

    fun isSyncing(userWalletId: UserWalletId): Flow<Boolean>
}