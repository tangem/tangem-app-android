package com.tangem.features.collectibles.impl.onboarding.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.message.DialogMessage
import arrow.core.Either
import arrow.core.left
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.collectibles.usecase.CreateOrReactivateCollectiblesAccountUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.domain.collectibles.CollectiblesAccountError
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncOrNull
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.account.isAccountCreated
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.models.wallet.isMultiCurrency
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.R
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ErrorSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.common.ui.handleRegionStatus
import com.tangem.features.collectibles.impl.onboarding.CollectiblesOnboardingBottomSheetConfig
import com.tangem.features.collectibles.impl.onboarding.CollectiblesOnboardingComponent
import com.tangem.features.collectibles.impl.onboarding.model.converter.CollectiblesOnboardingUMConverter
import com.tangem.features.collectibles.impl.onboarding.ui.state.CollectiblesOnboardingUM
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoriesPreloader
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@ModelScoped
@Suppress("LongParameterList")
internal class CollectiblesOnboardingModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val urlOpener: UrlOpener,
    private val messageSender: UiMessageSender,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val createOrReactivateCollectiblesAccountUseCase: CreateOrReactivateCollectiblesAccountUseCase,
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase,
    private val storiesPreloader: CollectiblesStoriesPreloader,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val collectiblesAccountStatusSupplier: CollectiblesAccountStatusSupplier,
    private val portfolioFetcherFactory: PortfolioFetcher.Factory,
    val portfolioSelectorController: PortfolioSelectorController,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesOnboardingComponent.Params>()

    val uiState: StateFlow<CollectiblesOnboardingUM>
        field = MutableStateFlow(
            CollectiblesOnboardingUMConverter(
                signMode = signModeOf(params.userWalletId),
            ).convert(
                value = CollectiblesOnboardingUMConverter.Callbacks(
                    onCloseClick = ::onCloseClick,
                    onCreateAccountClick = ::onCreateAccountClick,
                    onCollectiblesTermsClick = ::onCollectiblesTermsClick,
                    onTangemTermsClick = ::onTangemTermsClick,
                    onPrivacyNoticeClick = ::onPrivacyNoticeClick,
                ),
            ),
        )

    val bottomSheetNavigation = SlotNavigation<CollectiblesOnboardingBottomSheetConfig>()

    /** Lazy: reading every wallet's balances is only worth it once the chooser is actually opened. */
    val portfolioFetcher: PortfolioFetcher by lazy {
        portfolioFetcherFactory.create(
            mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true),
            scope = modelScope,
        )
    }

    val portfolioSelectorCallback = object : PortfolioSelectorComponent.BottomSheetCallback {
        override val onDismiss: () -> Unit = ::onDismissBottomSheet
        override val onBack: () -> Unit = ::onDismissBottomSheet
    }

    private val accountStatuses = MutableStateFlow<Map<UserWalletId, CollectiblesAccountStatusValue>>(emptyMap())

    init {
        storiesPreloader.preload()
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.OnboardingScreenOpened(params.entrySource))

        if (params.userWalletId == null) {
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.PacksOnboardingScreenOpened(params.entrySource))
            observeAccountStatuses()
            observeWalletChoice()
        }
    }

    private fun signModeOf(userWalletId: UserWalletId?): CollectiblesOnboardingUM.SignMode {
        if (userWalletId == null) return CollectiblesOnboardingUM.SignMode.None

        val isHotWallet = userWalletsListRepository.getSyncOrNull(userWalletId)?.isHotWallet == true
        return if (isHotWallet) CollectiblesOnboardingUM.SignMode.Hold else CollectiblesOnboardingUM.SignMode.CardTap
    }

    private fun onCloseClick() {
        router.pop()
    }

    private fun onCreateAccountClick() {
        TangemLogger.d("onboarding: Create Packs account button tapped, walletId=${params.userWalletId}")

        if (uiState.value.isCreatingAccount) {
            TangemLogger.d("onboarding: creation is already in progress, the repeated tap is ignored")
            return
        }

        analyticsEventHandler.send(CollectiblesAnalyticsEvent.CreatePacksAccountClicked())

        val userWalletId = params.userWalletId
        val onlyWallet = userWalletsListRepository.userWallets.value?.singleOrNull()?.takeIf(::isEligible)
        when {
            userWalletId != null -> createAccount(userWalletId)
            onlyWallet != null -> enterOnlyWallet(onlyWallet.walletId)
            else -> bottomSheetNavigation.activate(CollectiblesOnboardingBottomSheetConfig.WalletSelector)
        }
    }

    private fun enterOnlyWallet(userWalletId: UserWalletId) {
        TangemLogger.i("onboarding: the only wallet $userWalletId is taken without a choice")
        enterWallet(userWalletId)
    }

    /** Decides on a read status only: a `Loading` one would pass for "no account" and sign for an existing vault. */
    private fun enterWallet(userWalletId: UserWalletId) {
        uiState.update { it.copy(isCreatingAccount = true) }

        modelScope.launch {
            val status = accountStatuses
                .mapNotNull { statuses -> statuses[userWalletId] }
                .first { it !is CollectiblesAccountStatusValue.Loading }
            uiState.update { it.copy(isCreatingAccount = false) }

            when {
                // The chooser shows why the wallet can't be used yet
                status is CollectiblesAccountStatusValue.MissedDerivation ->
                    bottomSheetNavigation.activate(CollectiblesOnboardingBottomSheetConfig.WalletSelector)
                status.isAccountCreated -> router.replaceAll(CollectiblesRoute.Main(userWalletId = userWalletId))
                else -> createAccount(userWalletId)
            }
        }
    }

    private fun createAccount(userWalletId: UserWalletId) {
        // Raised before the launch: two taps within a frame would otherwise both get past the guard
        uiState.update { it.copy(isCreatingAccount = true) }

        modelScope.launch {
            if (isRegionAllowed(userWalletId)) {
                prepareAccount(userWalletId).fold(
                    ifLeft = ::onPrepareFailed,
                    ifRight = { onPrepared(userWalletId) },
                )
            }

            uiState.update { it.copy(isCreatingAccount = false) }
        }
    }

    fun onDismissBottomSheet() {
        bottomSheetNavigation.dismiss()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeAccountStatuses() {
        userWalletsListRepository.userWallets
            .map { wallets -> wallets.orEmpty().filter(::isEligible).map(UserWallet::walletId) }
            .distinctUntilChanged()
            .flatMapLatest(::accountStatusesOf)
            .onEach { statuses ->
                accountStatuses.value = statuses
                portfolioSelectorController.isEnabled.value = { wallet, _ ->
                    isEligible(wallet) && statuses[wallet.walletId] !is CollectiblesAccountStatusValue.MissedDerivation
                }
                portfolioSelectorController.walletBadge.value = { wallet ->
                    resourceReference(R.string.common_added).takeIf { statuses[wallet.walletId].isAccountCreated }
                }
            }
            .launchIn(modelScope)
    }

    /** A wallet whose status is not read yet is left out rather than holding back the others. */
    private fun accountStatusesOf(
        walletIds: List<UserWalletId>,
    ): Flow<Map<UserWalletId, CollectiblesAccountStatusValue>> {
        if (walletIds.isEmpty()) return flowOf(emptyMap())

        val statuses = walletIds.map { walletId ->
            collectiblesAccountStatusSupplier(walletId)
                .map<CollectiblesAccountStatusValue, Pair<UserWalletId, CollectiblesAccountStatusValue?>> { status ->
                    walletId to status
                }
                .onStart { emit(walletId to null) }
        }

        return combine(statuses) { pairs ->
            pairs.mapNotNull { (walletId, status) -> status?.let { walletId to it } }.toMap()
        }
    }

    private fun isEligible(wallet: UserWallet): Boolean = !wallet.isLocked && wallet.isMultiCurrency

    private fun observeWalletChoice() {
        // Collected from the start: the selection replays, so a later subscriber would get the previous choice again
        portfolioSelectorController.selectedAccount
            .filterNotNull()
            .onEach { accountId -> onWalletChosen(accountId.userWalletId) }
            .launchIn(modelScope)
    }

    private fun onWalletChosen(userWalletId: UserWalletId) {
        bottomSheetNavigation.dismiss()

        if (uiState.value.isCreatingAccount) return

        enterWallet(userWalletId)
    }

    private suspend fun isRegionAllowed(userWalletId: UserWalletId): Boolean {
        val status = getRegionStatusUseCase(userWalletId, skipCache = true)

        return handleRegionStatus(status) { countryCode ->
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.RegionRestrictionsShown(countryCode, RegionRestrictionSource.Onboarding),
            )
            bottomSheetNavigation.activate(CollectiblesOnboardingBottomSheetConfig.RegionRestricted(countryCode))
            // Keeps the loader while the sheet rises, or the button's label flashes back first
            delay(300.milliseconds)
        }
    }

    private suspend fun prepareAccount(userWalletId: UserWalletId): Either<CollectiblesAccountError, Unit> {
        val userWallet = userWalletsListRepository.getSyncOrNull(userWalletId)
            ?: run {
                TangemLogger.d("onboarding: wallet not found -> Unsupported")
                return CollectiblesAccountError.Unsupported.left()
            }

        return createOrReactivateCollectiblesAccountUseCase(userWallet)
    }

    private fun onPrepared(userWalletId: UserWalletId) {
        TangemLogger.d("onboarding: the gacha account is ready to use, going to Main")
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.OnboardingPassed())

        val main = CollectiblesRoute.Main(userWalletId = userWalletId)

        if (storiesPreloader.isReady()) {
            router.replaceAll(main, CollectiblesRoute.Stories)
        } else {
            router.replaceAll(main)
        }
    }

    private fun onPrepareFailed(error: CollectiblesAccountError) {
        TangemLogger.d("onboarding: account creation failed: $error")

        // A card refusal is already on the NFC sheet, and a cancellation is the user's own choice: neither needs a dialog
        if (error is CollectiblesAccountError.CardError || error is CollectiblesAccountError.Cancelled) return

        TangemLogger.e("Failed to create the collectibles account: $error")
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Onboarding))

        messageSender.send(
            DialogMessage(
                title = TextReference.Res(R.string.common_something_went_wrong),
                message = TextReference.Res(R.string.collectibles_welcome_creation_failed_message),
            ),
        )
    }

    private fun onCollectiblesTermsClick() {
        urlOpener.openUrl(COLLECTOR_CRYPT_TERMS_URL)
    }

    private fun onTangemTermsClick() {
        urlOpener.openUrl(TANGEM_TERMS_URL)
    }

    private fun onPrivacyNoticeClick() {
        urlOpener.openUrl(PRIVACY_NOTICE_URL)
    }

    private companion object {

        const val COLLECTOR_CRYPT_TERMS_URL = "https://collectorcrypt.com/terms-of-service"
        const val TANGEM_TERMS_URL = "https://tangem.com/tangem_tos.html"
        const val PRIVACY_NOTICE_URL = "https://tangem.com/privacy-policy.html"
    }
}