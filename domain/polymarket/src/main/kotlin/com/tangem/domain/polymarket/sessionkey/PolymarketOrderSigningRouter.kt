package com.tangem.domain.polymarket.sessionkey

import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PredictionOrderFailure
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderError
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.utils.logging.TangemLogger
import java.time.Clock
import java.time.Duration

class PolymarketOrderSigningRouter(
    private val polymarketRepository: PolymarketRepository,
    private val sessionKeyStore: PolymarketSessionKeyStore,
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
    private val operationRunner: PolymarketSessionKeyOperationRunner,
    private val clock: Clock,
) {

    suspend fun route(addresses: PolymarketAddresses): PredictionOrderSigningRoute {
        val userWalletId = addresses.userWalletId
        val sessionKeyAddress = sessionKeyStore.heldAddress(userWalletId) ?: return PredictionOrderSigningRoute.Owner

        val tradability = tradability(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)
        if (tradability is PolymarketSessionKeyTradability.Untradable) return owner(reason = tradability.reason)

        val identity = sessionCredentialsProvider.get(userWalletId)
            .getOrElse { error -> return owner(reason = "the session credentials could not be derived: $error") }
        if (!identity.address.equals(sessionKeyAddress, ignoreCase = true)) {
            return owner(reason = "the session credentials belong to another key")
        }
        if (isOperationInFlight(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)) {
            return PredictionOrderSigningRoute.Owner
        }

        return PredictionOrderSigningRoute.Session(identity = identity)
    }

    suspend fun isOperationInFlight(userWalletId: UserWalletId, sessionKeyAddress: String): Boolean {
        val isInFlight = operationRunner.isInFlight(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)
        if (isInFlight) TangemLogger.i("The session key may not sign the Polymarket order: an own operation runs")
        return isInFlight
    }

    suspend fun sessionKeySigningWindow(userWalletId: UserWalletId): Duration? {
        val sessionKeyAddress = sessionKeyStore.heldAddress(userWalletId) ?: return null
        val tradability = tradability(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)
        if (tradability !is PolymarketSessionKeyTradability.Tradable) return null

        val signingDeadline = tradability.validUntil - PolymarketSessionKeyAssessor.SIGNING_EXPIRY_MARGIN
        return Duration.between(clock.instant(), signingDeadline).takeIf { window -> window > Duration.ZERO }
    }

    suspend fun reportRefused(
        addresses: PolymarketAddresses,
        identity: PolymarketClobIdentity.Session,
        error: PredictionPlaceOrderError,
    ) {
        TangemLogger.e("The exchange refused the order signed with session key ${identity.address}: $error")
        tradingStore.markRefused(addresses.userWalletId, identity.address)
    }

    suspend fun reportSigningFailed(
        addresses: PolymarketAddresses,
        identity: PolymarketClobIdentity.Session,
        failure: PredictionOrderFailure,
    ) {
        TangemLogger.e("Session key ${identity.address} could not sign the order: $failure")
        tradingStore.markRefused(addresses.userWalletId, identity.address)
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