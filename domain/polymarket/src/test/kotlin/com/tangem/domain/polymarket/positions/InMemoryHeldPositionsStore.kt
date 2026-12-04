package com.tangem.domain.polymarket.positions

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketHeldPositionsStore
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal class InMemoryHeldPositionsStore : PolymarketHeldPositionsStore {

    private val positions = MutableStateFlow(emptyMap<UserWalletId, PolymarketHeldPositions>())

    override fun observe(userWalletId: UserWalletId): Flow<PolymarketHeldPositions> =
        positions.map { get(userWalletId) }.distinctUntilChanged()

    override fun get(userWalletId: UserWalletId): PolymarketHeldPositions =
        positions.value[userWalletId] ?: PolymarketHeldPositions()

    override fun update(userWalletId: UserWalletId, transform: (PolymarketHeldPositions) -> PolymarketHeldPositions) {
        positions.update { it + (userWalletId to transform(it[userWalletId] ?: PolymarketHeldPositions())) }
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