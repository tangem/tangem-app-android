package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.collectibles.repository.CollectiblesInventoryRepository
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

class RefreshCollectiblesInventoryUseCase @Inject constructor(
    private val repository: CollectiblesInventoryRepository,
) {

    suspend operator fun invoke(userWalletId: UserWalletId): Either<CollectiblesError, Unit> {
        return repository.refresh(userWalletId)
    }
}