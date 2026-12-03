package com.tangem.features.polymarket.impl.main.model

import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.usecase.CheckPredictionWithdrawAvailabilityUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal class PredictionWithdrawAvailability(
    private val checkAvailability: CheckPredictionWithdrawAvailabilityUseCase,
    private val userWalletId: UserWalletId,
    accountStatus: Flow<PredictionAccountStatusValue>,
    scope: CoroutineScope,
) {

    private val probeAttempts = MutableStateFlow(value = 0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State> = combine(
        accountStatus.filterNot { it is PredictionAccountStatusValue.Loading },
        probeAttempts,
        ::Pair,
    )
        .distinctUntilChangedBy { (status, attempt) -> status::class to attempt }
        .mapLatest { (status, _) ->
            if (checkAvailability(userWalletId = userWalletId, accountStatus = status)) {
                State.AVAILABLE
            } else {
                State.UNAVAILABLE
            }
        }
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = State.LOADING)

    fun recheck() {
        probeAttempts.update { it + 1 }
    }

    enum class State { LOADING, AVAILABLE, UNAVAILABLE }
}