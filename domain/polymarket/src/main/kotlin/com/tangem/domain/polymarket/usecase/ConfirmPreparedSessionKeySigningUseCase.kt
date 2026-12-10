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
    ): PredictionOrderSigningRoute.Session? {
        val userWalletId = addresses.userWalletId
        val sessionKeyAddress = prepared.route.identity.address
        val signingDeadline = prepared.validUntil - PolymarketSessionKeyAssessor.SIGNING_EXPIRY_MARGIN
        return when {
            operationRunner.isInFlight(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress) -> {
                ownerMustConfirm(reason = "an own session key operation runs")
            }
            !clock.instant().isBefore(signingDeadline) -> ownerMustConfirm(reason = "the signing window has closed")
            tradingStore.isMissingOnExchange(userWalletId, sessionKeyAddress) -> {
                ownerMustConfirm(reason = "the session key is gone from Polymarket")
            }
            !tradingStore.isReadyOnExchange(userWalletId, sessionKeyAddress, prepared.validUntil) -> {
                ownerMustConfirm(reason = "Polymarket readiness of the session key is not recorded")
            }
            else -> prepared.route
        }
    }

    private fun ownerMustConfirm(reason: String): PredictionOrderSigningRoute.Session? {
        TangemLogger.i("The session key cannot sign the Polymarket order: $reason")
        return null
    }
}