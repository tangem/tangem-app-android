package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update

internal class PredictionWithdrawAvailability(
    private val checkAvailability: CheckPredictionWithdrawAvailabilityUseCase,
    accountStatus: Flow<PredictionAccountStatusValue>,
    scope: CoroutineScope,
) {

    private val probeAttempts = MutableStateFlow(value = 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State> = accountStatus
        .filterNot { it is PredictionAccountStatusValue.Loading }
        .distinctUntilChangedBy { (it as? PredictionAccountStatusValue.Active)?.depositAddress }
        .transformLatest { status ->
            emit(State.LOADING)
            emitAll(probeAttempts.mapLatest { if (checkAvailability(status)) State.AVAILABLE else State.UNAVAILABLE })
        }
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = State.LOADING)

    fun recheck() {
        probeAttempts.update { it + 1 }
    }

    enum class State { LOADING, AVAILABLE, UNAVAILABLE }
}