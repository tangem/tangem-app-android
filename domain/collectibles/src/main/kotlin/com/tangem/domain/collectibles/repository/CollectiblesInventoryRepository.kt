package com.tangem.domain.collectibles.repository

import arrow.core.Either
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow

/** Cards held by the wallet's collectibles owner address, combined with their buyback offers. */
interface CollectiblesInventoryRepository {

    /** The stored inventory: `null` until it is loaded once. A failed [refresh] leaves it as it was. */
    fun observe(userWalletId: UserWalletId): Flow<List<CollectibleInventoryItem>?>

    /** Reads the stored inventory only; `null` when the card is not in it or nothing is loaded yet. */
    suspend fun getByAddress(userWalletId: UserWalletId, nftAddress: String): CollectibleInventoryItem?

    suspend fun refresh(userWalletId: UserWalletId): Either<CollectiblesError, Unit>

    suspend fun remove(userWalletId: UserWalletId, nftAddress: String): Either<CollectiblesError, Unit>

    suspend fun clear(userWalletIds: List<UserWalletId>)
}