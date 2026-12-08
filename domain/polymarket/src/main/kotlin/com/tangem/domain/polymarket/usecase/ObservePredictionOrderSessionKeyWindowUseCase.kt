package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.interactor.PolymarketSessionKeyOverview
import com.tangem.domain.polymarket.model.newestFor
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyAssessor
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStateService
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import java.time.Clock
import java.time.Duration
import kotlin.time.Duration.Companion.seconds

class ObservePredictionOrderSessionKeyWindowUseCase(
    private val stateService: PolymarketSessionKeyStateService,
    private val operationRunner: PolymarketSessionKeyOperationRunner,
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val clock: Clock,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(userWalletId: UserWalletId): Flow<Duration?> = combine(
        stateService.observeRefreshed(userWalletId),
        operationRunner.observe(userWalletId).map { state -> state.running?.id }.distinctUntilChanged(),
    ) { overview, _ -> overview.getOrNull() }
        .transformLatest { overview -> emitSigningWindow(userWalletId = userWalletId, overview = overview) }
        .distinctUntilChanged()

    private suspend fun FlowCollector<Duration?>.emitSigningWindow(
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
        emit(overview.signingWindow(sessionKeyAddress))
    }

    private fun PolymarketSessionKeyOverview.signingWindow(sessionKeyAddress: String): Duration? {
        val validUntil = wallet.sessionKeys.newestFor(sessionKeyAddress)?.validUntil ?: return null
        val signingDeadline = validUntil - PolymarketSessionKeyAssessor.SIGNING_EXPIRY_MARGIN
        return Duration.between(clock.instant(), signingDeadline).takeIf { window -> window > Duration.ZERO }
    }

    private companion object {
        val IN_FLIGHT_RECHECK = 5.seconds
    }
}