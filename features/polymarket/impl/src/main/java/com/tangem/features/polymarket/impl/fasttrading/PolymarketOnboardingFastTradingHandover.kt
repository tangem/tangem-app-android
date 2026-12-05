package com.tangem.features.polymarket.impl.fasttrading

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketOnboardingFastTrading
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRequest
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationStart
import com.tangem.domain.polymarket.usecase.StartPolymarketSessionKeyOperationUseCase
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Takes what an onboarding run brought for fast trading. A signed authorization is sent in the background; a
 * request that ended without one, or could not be sent, is kept until the feature reports it: the gate that
 * learns of it closes at that very moment.
 */
@Singleton
internal class PolymarketOnboardingFastTradingHandover @Inject constructor(
    private val startSessionKeyOperation: StartPolymarketSessionKeyOperationUseCase,
) {

    private val failedWallets = MutableStateFlow<Set<UserWalletId>>(emptySet())

    fun accept(userWalletId: UserWalletId, fastTrading: PolymarketOnboardingFastTrading) {
        val isSending = when (fastTrading) {
            PolymarketOnboardingFastTrading.NotRequested -> return
            PolymarketOnboardingFastTrading.NotEnabled -> false
            is PolymarketOnboardingFastTrading.Signed -> send(userWalletId, fastTrading.authorization)
        }

        if (!isSending) reportFailure(userWalletId)
    }

    fun reportFailure(userWalletId: UserWalletId) {
        failedWallets.update { it + userWalletId }
    }

    fun observeFailure(userWalletId: UserWalletId): Flow<Boolean> =
        failedWallets.map { userWalletId in it }.distinctUntilChanged()

    fun acknowledgeFailure(userWalletId: UserWalletId) {
        failedWallets.update { it - userWalletId }
    }

    private fun send(userWalletId: UserWalletId, authorization: PolymarketSessionKeyAuthorization): Boolean {
        val request = PolymarketSessionKeyOperationRequest.ActivateSigned(authorization)

        return when (startSessionKeyOperation(userWalletId, request)) {
            is PolymarketSessionKeyOperationStart.Started -> true
            PolymarketSessionKeyOperationStart.Busy -> {
                TangemLogger.e("Polymarket fast trading signed at onboarding not sent: another operation is running")
                false
            }
        }
    }
}