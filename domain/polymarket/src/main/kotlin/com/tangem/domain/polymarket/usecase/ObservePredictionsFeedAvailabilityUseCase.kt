package com.tangem.domain.polymarket.usecase

import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalCoroutinesApi::class)
class ObservePredictionsFeedAvailabilityUseCase(
    private val userWalletsListRepository: UserWalletsListRepository,
    private val getPolymarketEligibleWallets: GetPolymarketEligibleWalletsUseCase,
    private val polymarketOnboardedStore: PolymarketOnboardedStore,
) {

    operator fun invoke(isExperimentOn: Boolean): Flow<Boolean> = userWalletsListRepository.userWallets
        .map { wallets -> wallets.orEmpty().filter(getPolymarketEligibleWallets::isEligible).map(UserWallet::walletId) }
        .distinctUntilChanged()
        .flatMapLatest { walletIds ->
            when {
                walletIds.isEmpty() -> flowOf(false)
                isExperimentOn -> flowOf(true)
                else -> combine(walletIds.map(polymarketOnboardedStore::isOnboarded)) { flags -> flags.any { it } }
            }
        }
        .distinctUntilChanged()
}