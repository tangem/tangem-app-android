package com.tangem.data.polymarket.store

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketHeldPositionsStore
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal class DefaultPolymarketHeldPositionsStore : PolymarketHeldPositionsStore {

    private val positions = MutableStateFlow(emptyMap<UserWalletId, PolymarketHeldPositions>())

    override fun observe(userWalletId: UserWalletId): Flow<PolymarketHeldPositions> =
        positions.map { it[userWalletId] ?: PolymarketHeldPositions() }.distinctUntilChanged()

    override fun get(userWalletId: UserWalletId): PolymarketHeldPositions =
        positions.value[userWalletId] ?: PolymarketHeldPositions()

    override fun update(userWalletId: UserWalletId, transform: (PolymarketHeldPositions) -> PolymarketHeldPositions) {
        positions.update { stored ->
            stored + (userWalletId to transform(stored[userWalletId] ?: PolymarketHeldPositions()))
        }
    }

    override fun updateExisting(
        userWalletId: UserWalletId,
        transform: (PolymarketHeldPositions) -> PolymarketHeldPositions,
    ) {
        positions.update { stored ->
            val existing = stored[userWalletId] ?: return@update stored
            stored + (userWalletId to transform(existing))
        }
    }

    override fun clear(userWalletId: UserWalletId) {
        positions.update { it - userWalletId }
    }
}