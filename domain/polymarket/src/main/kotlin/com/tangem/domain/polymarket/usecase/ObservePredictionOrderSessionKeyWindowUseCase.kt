package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import java.time.Duration

class ObservePredictionOrderSessionKeyWindowUseCase(
    private val observeSessionKeyOperationUseCase: ObservePolymarketSessionKeyOperationUseCase,
    private val getPredictionOrderSessionKeyWindowUseCase: GetPredictionOrderSessionKeyWindowUseCase,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(userWalletId: UserWalletId): Flow<Duration?> = observeSessionKeyOperationUseCase(userWalletId)
        .map { operation -> operation?.id }
        .distinctUntilChanged()
        .mapLatest { getPredictionOrderSessionKeyWindowUseCase(userWalletId = userWalletId) }
}