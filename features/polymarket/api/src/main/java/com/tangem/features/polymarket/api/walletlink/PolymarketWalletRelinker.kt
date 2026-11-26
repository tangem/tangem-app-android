package com.tangem.features.polymarket.api.walletlink

import com.tangem.domain.models.wallet.UserWalletId

interface PolymarketWalletRelinker {

    suspend fun relink(userWalletId: UserWalletId): Boolean

    fun stopAsking(userWalletId: UserWalletId)
}