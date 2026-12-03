package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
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
    hasDepositAddress: Flow<Boolean?>,
    scope: CoroutineScope,
) {

    private val probeAttempts = MutableStateFlow(value = 0)

    private var isSettledWithAddress = false

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State> = combine(
        hasDepositAddress.distinctUntilChanged(),
        probeAttempts,
    ) { hasDepositAddress, _ -> hasDepositAddress }
        .transformLatest { hasDepositAddress ->
            when (hasDepositAddress) {
                null -> if (!isSettledWithAddress) emit(State.LOADING)
                true -> {
                    if (!isSettledWithAddress) emit(State.LOADING)
                    val isAvailable = checkAvailability(userWalletId = userWalletId)
                    isSettledWithAddress = true
                    emit(if (isAvailable) State.AVAILABLE else State.UNAVAILABLE)
                }
                false -> {
                    isSettledWithAddress = false
                    emit(State.UNAVAILABLE)
                }
            }
        }
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = State.LOADING)

    fun recheck() {
        probeAttempts.update { it + 1 }
    }

    enum class State { LOADING, AVAILABLE, UNAVAILABLE }
}