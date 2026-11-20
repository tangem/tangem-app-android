package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

/** Reads a card the inventory already holds; a card that is not there is a [CollectiblesError.Unknown]. */
class GetCollectibleInventoryItemUseCase @Inject constructor(
    private val repository: CollectiblesInventoryRepository,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        nftAddress: String,
    ): Either<CollectiblesError, CollectibleInventoryItem> = either {
        val item = repository.getByAddress(userWalletId = userWalletId, nftAddress = nftAddress).bind()
        ensureNotNull(item) {
            CollectiblesError.Unknown(NoSuchElementException("Collectible $nftAddress is not in the inventory cache"))
        }
    }
}