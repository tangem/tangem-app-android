package com.tangem.domain.polymarket.usecase

import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradability
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.tradability
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.utils.logging.TangemLogger
import java.time.Clock

class GetPredictionOrderSigningRouteUseCase(
    private val polymarketRepository: PolymarketRepository,
    private val sessionKeyStore: PolymarketSessionKeyStore,
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
    private val operationRunner: PolymarketSessionKeyOperationRunner,
    private val clock: Clock,
) {

    suspend operator fun invoke(addresses: PolymarketAddresses): PredictionOrderSigningRoute {
        val userWalletId = addresses.userWalletId
        val sessionKeyAddress = sessionKeyStore.heldAddress(userWalletId) ?: return PredictionOrderSigningRoute.Owner

        val tradability = tradability(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)
        if (tradability is PolymarketSessionKeyTradability.Untradable) return owner(reason = tradability.reason)

        val identity = sessionCredentialsProvider.get(userWalletId)
            .getOrElse { error -> return owner(reason = "the session credentials could not be derived: $error") }
        if (!identity.address.equals(sessionKeyAddress, ignoreCase = true)) {
            return owner(reason = "the session credentials belong to another key")
        }
        if (operationRunner.isInFlight(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)) {
            TangemLogger.i("The session key may not sign the Polymarket order: an own operation runs")
            return PredictionOrderSigningRoute.Owner
        }

        return PredictionOrderSigningRoute.Session(identity = identity)
    }

    private suspend fun tradability(
        userWalletId: UserWalletId,
        sessionKeyAddress: String,
    ): PolymarketSessionKeyTradability {
        val tradability = tradingStore.tradability(
            userWalletId = userWalletId,
            sessionKeyAddress = sessionKeyAddress,
            clock = clock,
            readWallet = { polymarketRepository.getWalletStatusByWalletId(walletId = userWalletId.stringValue) },
        )
        val isInFlight = operationRunner.isInFlight(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)
        if (isInFlight) {
            return PolymarketSessionKeyTradability.Untradable(reason = "an own session key operation is in progress")
        }
        return tradability
    }

    private fun owner(reason: String): PredictionOrderSigningRoute {
        TangemLogger.i("The session key cannot sign the Polymarket order: $reason")
        return PredictionOrderSigningRoute.Owner
    }
}