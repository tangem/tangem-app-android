package com.tangem.domain.polymarket.walletlink

import com.tangem.domain.models.wallet.UserWalletId

interface PolymarketWalletRelinker {

    suspend fun relink(userWalletId: UserWalletId): Boolean

    fun stopAsking(userWalletId: UserWalletId)
}