package com.tangem.domain.tangempay.repository

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft

interface MoonpayWithdrawDraftStore {

    suspend fun getAll(userWalletId: UserWalletId): List<MoonpayWithdrawDraft>

    suspend fun save(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft)

    suspend fun remove(userWalletId: UserWalletId, orderId: String)

    suspend fun clear(userWalletId: UserWalletId)
}