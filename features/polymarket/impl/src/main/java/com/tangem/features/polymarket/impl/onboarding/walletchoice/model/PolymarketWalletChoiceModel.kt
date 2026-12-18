package com.tangem.features.polymarket.impl.onboarding.walletchoice.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Model of the "Choose wallet" sheet opened from Welcome: offers every eligible wallet and marks the ones that
 * already have an account.
 */
@ModelScoped
internal class PolymarketWalletChoiceModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val getEligibleWalletsUseCase: GetPolymarketEligibleWalletsUseCase,
    private val onboardedStore: PolymarketOnboardedStore,
    val portfolioSelectorController: PortfolioSelectorController,
    portfolioFetcherFactory: PortfolioFetcher.Factory,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val callback = paramsContainer.require<Params>().callback

    val portfolioFetcher: PortfolioFetcher by lazy {
        portfolioFetcherFactory.create(
            mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = false),
            scope = modelScope,
        )
    }

    val bottomSheetCallback = object : PortfolioSelectorComponent.BottomSheetCallback {
        override val onDismiss: () -> Unit = ::dismiss
        override val onBack: () -> Unit = ::dismiss
    }

    init {
        portfolioSelectorController.isEnabled.value = { wallet, _ -> getEligibleWalletsUseCase.isEligible(wallet) }
        markAddedWallets()
        observeChoice()
    }

    fun dismiss() {
        callback.onWalletChoiceDismiss()
    }

    private fun markAddedWallets() {
        modelScope.launch {
            val walletIds = withContext(dispatchers.default) { getEligibleWalletsUseCase() }.map { it.walletId }

            observeAddedWalletIds(walletIds).collect { addedWalletIds ->
                portfolioSelectorController.walletBadge.value = { wallet -> wallet.addedBadge(addedWalletIds) }
            }
        }
    }

    private fun observeAddedWalletIds(walletIds: List<UserWalletId>): Flow<Set<UserWalletId>> {
        if (walletIds.isEmpty()) return flowOf(emptySet())

        val addedWalletIdFlows = walletIds.map { walletId ->
            onboardedStore.isOnboarded(walletId).map { isOnboarded -> walletId.takeIf { isOnboarded } }
        }
        return combine(addedWalletIdFlows) { addedWalletIds -> addedWalletIds.filterNotNull().toSet() }
            .distinctUntilChanged()
    }

    private fun observeChoice() {
        portfolioSelectorController.selectedAccount
            .filterNotNull()
            .map { accountId -> accountId.userWalletId }
            .distinctUntilChanged()
            .onEach { walletId ->
                val isAdded = onboardedStore.isOnboardedSync(walletId)
                TangemLogger.i("Wallet choice: wallet $walletId picked, added=$isAdded")
                callback.onWalletChosen(userWalletId = walletId, isAdded = isAdded)
            }
            .launchIn(modelScope)
    }

    private fun UserWallet.addedBadge(addedWalletIds: Set<UserWalletId>): TextReference? =
        resourceReference(R.string.common_added).takeIf { walletId in addedWalletIds }

    data class Params(val callback: Callback)

    interface Callback {

        /** @param isAdded whether [userWalletId] already has an account */
        fun onWalletChosen(userWalletId: UserWalletId, isAdded: Boolean)

        fun onWalletChoiceDismiss()
    }
}