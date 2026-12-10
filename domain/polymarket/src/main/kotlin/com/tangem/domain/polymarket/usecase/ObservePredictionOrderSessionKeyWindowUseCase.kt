package com.tangem.domain.polymarket.usecase

import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.model.PredictionOrderSessionKeyWindow
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.domain.polymarket.model.newestFor
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessor
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStateService
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinDuration

class ObservePredictionOrderSessionKeyWindowUseCase(
    private val stateService: PolymarketSessionKeyStateService,
    private val operationRunner: PolymarketSessionKeyOperationRunner,
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
    private val clock: Clock,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(userWalletId: UserWalletId): Flow<PredictionOrderSessionKeyWindow?> = combine(
        stateService.observeRefreshed(userWalletId),
        operationRunner.observe(userWalletId).map { state -> state.running?.id }.distinctUntilChanged(),
    ) { overview, _ -> overview.getOrNull() }
        .transformLatest { overview -> emitSigningWindow(userWalletId = userWalletId, overview = overview) }
        .distinctUntilChanged()

    private suspend fun FlowCollector<PredictionOrderSessionKeyWindow?>.emitSigningWindow(
        userWalletId: UserWalletId,
        overview: PolymarketSessionKeyOverview?,
    ) {
        val sessionKeyAddress = overview?.localKeyAddress?.takeIf { address ->
            overview.isTradable && !tradingStore.isRefused(userWalletId, address)
        }
        if (sessionKeyAddress == null) {
            emit(null)
            return
        }
        while (operationRunner.isInFlight(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress)) {
            emit(null)
            delay(IN_FLIGHT_RECHECK)
        }
        val validUntil = overview.wallet.sessionKeys.newestFor(sessionKeyAddress)?.validUntil
        val window = validUntil?.let(::signingWindow)
        if (validUntil == null || window == null) {
            emit(null)
            return
        }
        if (!tradingStore.isReadyOnExchange(userWalletId, sessionKeyAddress, validUntil)) {
            TangemLogger.i("The session key route could not be prepared: Polymarket readiness is not recorded")
            emit(null)
            return
        }
        val closesAt = validUntil - PolymarketSessionKeyAssessor.SIGNING_EXPIRY_MARGIN
        emit(PredictionOrderSessionKeyWindow(prepared = null, closesAt = closesAt))
        withTimeoutOrNull(window.toKotlinDuration()) {
            prepare(userWalletId = userWalletId, sessionKeyAddress = sessionKeyAddress, validUntil = validUntil)
        }?.let { prepared -> emit(PredictionOrderSessionKeyWindow(prepared = prepared, closesAt = closesAt)) }
        signingWindow(validUntil)?.let { remaining -> delay(remaining.toKotlinDuration()) }
        emit(null)
    }

    private suspend fun prepare(
        userWalletId: UserWalletId,
        sessionKeyAddress: String,
        validUntil: Instant,
    ): PreparedSessionKeySigning? {
        val identity = sessionCredentialsProvider.get(userWalletId).getOrElse { return null }
        if (!identity.address.equals(sessionKeyAddress, ignoreCase = true)) {
            TangemLogger.i("The session key route could not be prepared: the credentials belong to another key")
            return null
        }
        return PreparedSessionKeySigning(
            route = PredictionOrderSigningRoute.Session(identity = identity),
            validUntil = validUntil,
        )
    }

    private fun signingWindow(validUntil: Instant): Duration? {
        val signingDeadline = validUntil - PolymarketSessionKeyAssessor.SIGNING_EXPIRY_MARGIN
        return Duration.between(clock.instant(), signingDeadline).takeIf { window -> window > Duration.ZERO }
    }

    private companion object {
        val IN_FLIGHT_RECHECK = 5.seconds
    }
}