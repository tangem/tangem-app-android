package com.tangem.domain.polymarket

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import kotlinx.coroutines.flow.Flow

interface PolymarketHeldPositionsStore {

    fun observe(userWalletId: UserWalletId): Flow<PolymarketHeldPositions>

    fun get(userWalletId: UserWalletId): PolymarketHeldPositions

    fun update(userWalletId: UserWalletId, transform: (PolymarketHeldPositions) -> PolymarketHeldPositions)

    fun updateExisting(userWalletId: UserWalletId, transform: (PolymarketHeldPositions) -> PolymarketHeldPositions)

    fun clear(userWalletId: UserWalletId)
}