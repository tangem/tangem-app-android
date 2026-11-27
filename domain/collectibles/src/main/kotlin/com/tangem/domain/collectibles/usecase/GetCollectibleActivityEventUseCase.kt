package com.tangem.domain.collectibles.usecase

import arrow.core.Either
import arrow.core.right
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

/** `null` when the log has no event with [eventId]. */
class GetCollectibleActivityEventUseCase @Inject constructor(private val stub: CollectiblesActivityLogStub) {

    @Suppress("UnusedParameter", "RedundantSuspendModifier")
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        eventId: String,
    ): Either<CollectiblesError, CollectibleActivityEvent?> {
        return stub.events().firstOrNull { event -> event.id == eventId }.right()
    }
}