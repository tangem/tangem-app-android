package com.tangem.domain.collectibles.usecase

import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogRepository
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

/** An event the activity log has shown; `null` when the log has no event with that id. */
class GetCollectibleActivityEventUseCase @Inject constructor(
    private val repository: CollectiblesActivityLogRepository,
) {

    suspend operator fun invoke(userWalletId: UserWalletId, eventId: String): CollectibleActivityEvent? =
        repository.getEvent(userWalletId = userWalletId, eventId = eventId)
}