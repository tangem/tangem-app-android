package com.tangem.domain.collectibles.usecase

import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogRepository
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

class ClearShownCollectibleActivityEventsUseCase @Inject constructor(
    private val repository: CollectiblesActivityLogRepository,
) {

    operator fun invoke(userWalletId: UserWalletId) = repository.clearShownEvents(userWalletId)
}