package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.right
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketActivityRepository
import com.tangem.domain.polymarket.model.PolymarketActivityError
import com.tangem.utils.logging.TangemLogger
import java.util.concurrent.ConcurrentHashMap

class ReconcilePredictionDepositsUseCase(
    private val activityRepository: PolymarketActivityRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
) {

    private val reconciledOnLaunch: MutableSet<UserWalletId> = ConcurrentHashMap.newKeySet()

    suspend operator fun invoke(userWalletId: UserWalletId): Either<PolymarketActivityError, Unit> {
        val addresses = deriveAddresses.stored(userWalletId = userWalletId) ?: return Unit.right()

        return activityRepository.reconcileDeposits(addresses = addresses)
            .map {}
            .onLeft { logger.e("Failed to ask for a deposits scan for $userWalletId: $it") }
    }

    suspend fun onLaunch(userWalletId: UserWalletId) {
        if (!reconciledOnLaunch.add(userWalletId)) return

        var isReconciled = false
        try {
            isReconciled = invoke(userWalletId = userWalletId).isRight()
        } finally {
            if (!isReconciled) reconciledOnLaunch.remove(userWalletId)
        }
    }

    private companion object {
        val logger = TangemLogger.withTag("ReconcilePredictionDeposits")
    }
}