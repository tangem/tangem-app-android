package com.tangem.domain.polymarket.usecase

import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessor
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.utils.logging.TangemLogger
import java.time.Clock

class ConfirmPreparedSessionKeySigningUseCase(
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val operationRunner: PolymarketSessionKeyOperationRunner,
    private val clock: Clock,
) {

    suspend operator fun invoke(
        prepared: PreparedSessionKeySigning,
        addresses: PolymarketAddresses,
    ): PredictionOrderSigningRoute {
        val userWalletId = addresses.userWalletId
        val sessionKeyAddress = prepared.route.identity.address
        val signingDeadline = prepared.validUntil - PolymarketSessionKeyAssessor.SIGNING_EXPIRY_MARGIN
        return when {
            prepared.userWalletId != userWalletId -> owner(reason = "the route was prepared for another wallet")
            operationRunner.isInFlight(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress) -> {
                owner(reason = "an own session key operation runs")
            }
            !clock.instant().isBefore(signingDeadline) -> owner(reason = "the signing window has closed")
            tradingStore.isRefused(userWalletId, sessionKeyAddress) -> {
                owner(reason = "the exchange refused the session key")
            }
            tradingStore.isMissingOnExchange(userWalletId, sessionKeyAddress) -> {
                owner(reason = "the session key is gone from Polymarket")
            }
            !tradingStore.isReadyOnExchange(userWalletId, sessionKeyAddress, prepared.validUntil) -> {
                owner(reason = "Polymarket readiness of the session key is not recorded")
            }
            else -> prepared.route
        }
    }

    private fun owner(reason: String): PredictionOrderSigningRoute {
        TangemLogger.i("The session key cannot sign the Polymarket order: $reason")
        return PredictionOrderSigningRoute.Owner
    }
}