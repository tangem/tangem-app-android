package com.tangem.domain.polymarket.sessionkey

import com.tangem.domain.models.wallet.UserWalletId

fun interface PolymarketSessionKeyOperationsInFlight {

    suspend fun isInFlight(userWalletId: UserWalletId): Boolean
}