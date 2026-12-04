package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.pushZooming
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase.Entry
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.features.collectibles.api.CollectiblesFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.features.collectibles.api.CollectiblesStartRoute
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.feed.components.v2.blocks.CollectiblesBlockComponent
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.ui.v2.state.FeedVideoBannerUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Entry into the collectibles on a tap — the wallet and the screen are settled by [GetCollectiblesEntryUseCase].
 *
 * The picker lives here rather than in the feature because collectibles are a full-screen entry of the root stack,
 * so a sheet raised inside it would scrim an empty screen. The block hides when every wallet's account waits for
 * the address sync ([CollectiblesAccountStatusValue.MissedDerivation]).
 */
@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class CollectiblesBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val collectiblesAccountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val getCollectiblesEntryUseCase: GetCollectiblesEntryUseCase,
    val portfolioSelectorController: PortfolioSelectorController,
    portfolioFetcherFactory: PortfolioFetcher.Factory,
    featureToggles: CollectiblesFeatureToggles,
    videoFactory: LoopingVideoController.Factory,
) : Model() {

    private val banner = FeedVideoBannerController(
        videoFactory = videoFactory,
        scope = modelScope,
        spec = FeedVideoBannerSpec(
            caption = resourceReference(R.string.collectibles_entrance_card_title),
            message = resourceReference(R.string.collectibles_entrance_card_subtitle),
            poster = R.drawable.ill_collectibles_feed_banner_poster,
            video = R.raw.collectibles_feed_banner,
            diagnosticsSubject = "Collectibles feed banner video",
        ),
        onClick = ::onClick,
    )

    val bannerState: StateFlow<FeedVideoBannerUM> = banner.state

    val isVisible: StateFlow<Boolean> = if (featureToggles.isCollectiblesEnabled) {
        observeEnterableWallet()
    } else {
        MutableStateFlow(false)
    }

    /** Read by the block's component, which owns the slot the chooser is shown in. */
    val bottomSheetNavigation = SlotNavigation<CollectiblesBlockComponent.WalletSelectorConfig>()

    /** Lazy: reading every wallet's balances is only worth it once the chooser is actually opened. */
    val portfolioFetcher: PortfolioFetcher by lazy {
        portfolioFetcherFactory.create(
            mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = false),
            scope = modelScope,
        )
    }

    val portfolioSelectorCallback = object : PortfolioSelectorComponent.BottomSheetCallback {
        override val onDismiss: () -> Unit = bottomSheetNavigation::dismiss
        override val onBack: () -> Unit = bottomSheetNavigation::dismiss
    }

    /**
     * The wallet picked in the chooser, held until the chooser has finished collapsing: the screen zooms out of
     * the card, which the sheet still covers while it slides away. The component reports the sheet gone through
     * [onWalletSheetClosed].
     */
    val walletAwaitingSheetClose: StateFlow<UserWalletId?>
        field = MutableStateFlow<UserWalletId?>(value = null)

    private val walletSelectionJob = JobHolder()

    fun onClick() {
        modelScope.launch { enter(getCollectiblesEntryUseCase()) }
    }

    fun onBannerVideoConditionsChange(conditions: BannerVideoConditions) {
        banner.onConditionsChange(conditions)
    }

    override fun onDestroy() {
        banner.release()
        super.onDestroy()
    }

    private fun enter(entry: Entry) {
        when (entry) {
            Entry.None -> TangemLogger.i("Collectibles: no enterable wallets; staying on the feed")
            is Entry.Open -> openCollectibles(entry.userWalletId, isOnboardingRequired = entry.isOnboardingRequired)
            is Entry.ChooseWallet -> showWalletSelector(enterable = entry.enterable)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeEnterableWallet(): StateFlow<Boolean> = userWalletsListRepository.userWallets
        .map { wallets -> wallets.orEmpty().filter(::isEligible).map(UserWallet::walletId) }
        .distinctUntilChanged()
        .flatMapLatest { walletIds ->
            if (walletIds.isEmpty()) return@flatMapLatest flowOf(true)

            combine(walletIds.map(collectiblesAccountStatusSupplier::invoke)) { statuses ->
                statuses.any { it !is CollectiblesAccountStatusValue.MissedDerivation }
            }
        }
        .distinctUntilChanged()
        .stateIn(scope = modelScope, started = SharingStarted.Eagerly, initialValue = true)

    private fun isEligible(wallet: UserWallet): Boolean = !wallet.isLocked && wallet.isMultiCurrency

    private fun showWalletSelector(enterable: Set<UserWalletId>) {
        portfolioSelectorController.isEnabled.value = { wallet, _ -> wallet.walletId in enterable }
        portfolioSelectorController.selectAccount(accountId = null)
        observeWalletSelection()
        bottomSheetNavigation.activate(CollectiblesBlockComponent.WalletSelectorConfig)
    }

    private fun observeWalletSelection() {
        portfolioSelectorController.selectedAccountWithData(portfolioFetcher)
            .map { it?.first?.walletId }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach { walletId ->
                bottomSheetNavigation.dismiss()
                openWhenSheetClosed(walletId)
            }
            .launchIn(modelScope)
            .saveIn(walletSelectionJob)
    }

    private fun openWhenSheetClosed(walletId: UserWalletId) {
        walletAwaitingSheetClose.value = walletId
    }

    fun onWalletSheetClosed(walletId: UserWalletId) {
        walletAwaitingSheetClose.value = null
        modelScope.launch {
            val status = collectiblesAccountStatusSupplier(walletId).first()
            openCollectibles(walletId, isOnboardingRequired = status is CollectiblesAccountStatusValue.NotOnboarded)
        }
    }

    private fun openCollectibles(userWalletId: UserWalletId, isOnboardingRequired: Boolean) {
        val startRoute = if (isOnboardingRequired) {
            CollectiblesStartRoute.Onboarding
        } else {
            CollectiblesStartRoute.Main
        }

        banner.hide()
        router.pushZooming(
            route = CollectiblesFeatureEntry(
                userWalletId = userWalletId,
                startRoute = startRoute,
                source = CollectiblesEntrySource.Shtorka,
            ),
            sourceKey = CollectiblesBlockComponent.SHARED_TRANSITION_KEY,
        )
    }
}