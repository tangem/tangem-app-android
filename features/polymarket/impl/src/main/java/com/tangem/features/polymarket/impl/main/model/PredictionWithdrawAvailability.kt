package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import com.tangem.features.polymarket.impl.common.funding.RequisitesState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

internal class PredictionWithdrawAvailability(
    private val checkAvailability: CheckPredictionWithdrawAvailabilityUseCase,
    private val userWalletId: UserWalletId,
    requisites: Flow<RequisitesState>,
    hasDepositAddress: Flow<Boolean>,
    scope: CoroutineScope,
) {

    private val probeAttempts = MutableStateFlow(value = 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State> = combine(
        requisites,
        hasDepositAddress.distinctUntilChanged(),
        probeAttempts,
    ) { requisites, hasDepositAddress, _ -> requisites to hasDepositAddress }
        .transformLatest { (requisites, hasDepositAddress) ->
            when (requisites) {
                RequisitesState.Loading -> emit(State.LOADING)
                is RequisitesState.Ready -> emit(State.AVAILABLE)
                RequisitesState.Failed -> if (hasDepositAddress) {
                    emit(State.LOADING)
                    emit(if (checkAvailability(userWalletId = userWalletId)) State.AVAILABLE else State.UNAVAILABLE)
                } else {
                    emit(State.UNAVAILABLE)
                }
            }
        }
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = State.LOADING)

    fun retryIfUnavailable() {
        if (state.value == State.UNAVAILABLE) probeAttempts.update { it + 1 }
    }

    enum class State { LOADING, AVAILABLE, UNAVAILABLE }
}