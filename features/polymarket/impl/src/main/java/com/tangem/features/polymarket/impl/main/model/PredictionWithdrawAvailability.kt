package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketBridgeAsset
import com.tangem.features.polymarket.impl.common.funding.RequisitesState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

internal class PredictionWithdrawAvailability(
    private val bridgeRepository: PolymarketBridgeRepository,
    requisites: Flow<RequisitesState>,
    scope: CoroutineScope,
) {

    private val probeAttempts = MutableStateFlow(value = 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State> = combine(requisites, probeAttempts) { requisites, _ -> requisites }
        .transformLatest { requisites ->
            when (requisites) {
                RequisitesState.Loading -> emit(State.LOADING)
                is RequisitesState.Ready -> emit(State.AVAILABLE)
                RequisitesState.Failed -> {
                    emit(State.LOADING)
                    emit(probeSupportedAssets())
                }
            }
        }
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = State.LOADING)

    fun retryIfUnavailable() {
        if (state.value == State.UNAVAILABLE) probeAttempts.update { it + 1 }
    }

    private suspend fun probeSupportedAssets(): State = bridgeRepository.refreshSupportedAssets().fold(
        ifLeft = { State.UNAVAILABLE },
        ifRight = { assets -> if (assets.any { it.isCollateral() }) State.AVAILABLE else State.UNAVAILABLE },
    )

    private fun PolymarketBridgeAsset.isCollateral(): Boolean = chainId == POLYGON_CHAIN_ID &&
        tokenAddress.equals(PolymarketContracts.USDC_TOKEN_ADDRESS, ignoreCase = true)

    enum class State { LOADING, AVAILABLE, UNAVAILABLE }

    private companion object {
        val POLYGON_CHAIN_ID: String = PolymarketContracts.CHAIN_ID.toString()
    }
}