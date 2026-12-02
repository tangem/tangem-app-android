package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
@OptIn(ExperimentalCoroutinesApi::class)
internal class PredictionsBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val predictionsAvailability: PredictionsAvailability,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val getPolymarketEligibleWallets: GetPolymarketEligibleWalletsUseCase,
    private val polymarketOnboardedStore: PolymarketOnboardedStore,
) : Model() {

    val isVisible: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val isExperimentOn = MutableStateFlow(false)

    init {
        eligibleWalletIds()
            .flatMapLatest { walletIds ->
                if (walletIds.isEmpty()) {
                    flowOf(false)
                } else {
                    combine(isExperimentOn, hasOnboardedWallet(walletIds)) { isOn, hasAccount -> isOn || hasAccount }
                }
            }
            .distinctUntilChanged()
            .onEach { isVisible.value = it }
            .launchIn(modelScope)
        refreshVisibility()
    }

    fun refreshVisibility() {
        modelScope.launch {
            isExperimentOn.value = predictionsAvailability.isAvailable()
        }
    }

    private fun eligibleWalletIds(): Flow<List<UserWalletId>> = userWalletsListRepository.userWallets
        .map { wallets -> wallets.orEmpty().filter(getPolymarketEligibleWallets::isEligible).map(UserWallet::walletId) }
        .distinctUntilChanged()

    private fun hasOnboardedWallet(walletIds: List<UserWalletId>): Flow<Boolean> =
        combine(walletIds.map(polymarketOnboardedStore::isOnboarded)) { flags -> flags.any { it } }
}