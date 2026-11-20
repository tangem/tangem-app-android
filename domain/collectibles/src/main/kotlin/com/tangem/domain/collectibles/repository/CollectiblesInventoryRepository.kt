package com.tangem.domain.collectibles.repository

import arrow.core.Either
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow

/** Cards held by the wallet's collectibles owner address, combined with their buyback offers. */
interface CollectiblesInventoryRepository {

    /**
     * Emits nothing until the cards are known: neither cached nor loaded yet. A failed load with nothing cached is
     * a left; a failed load over a cache keeps emitting the cache.
     */
    fun observe(userWalletId: UserWalletId): Flow<Either<CollectiblesError, List<CollectibleInventoryItem>>>

    /**
     * Reads the cache only, without a network request. `null` on the right when the card is not in the inventory or
     * the cards are not loaded yet.
     */
    suspend fun getByAddress(
        userWalletId: UserWalletId,
        nftAddress: String,
    ): Either<CollectiblesError, CollectibleInventoryItem?>

    suspend fun refresh(userWalletId: UserWalletId): Either<CollectiblesError, Unit>

    suspend fun clear(userWalletIds: List<UserWalletId>)
}