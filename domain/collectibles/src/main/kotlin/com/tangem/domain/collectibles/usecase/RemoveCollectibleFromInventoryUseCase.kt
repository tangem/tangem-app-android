package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

/** Drops a card that has left the wallet, e.g. one just sold back, from the stored inventory. */
class RemoveCollectibleFromInventoryUseCase @Inject constructor(
    private val repository: CollectiblesInventoryRepository,
) {

    suspend operator fun invoke(userWalletId: UserWalletId, nftAddress: String): Either<CollectiblesError, Unit> =
        repository.remove(userWalletId = userWalletId, nftAddress = nftAddress)
}