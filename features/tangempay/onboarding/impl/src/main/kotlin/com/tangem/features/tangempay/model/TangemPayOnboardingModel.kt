package com.tangem.features.tangempay.model

import com.tangem.core.res.R
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.features.tangempay.model.TangemPayOnboardingStarter.BackStack
import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import arrow.core.getOrElse
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.model.IssueMoneyAccountError
import com.tangem.domain.moneyaccount.usecase.IssueMoneyAccountUseCase
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.model.TangemPayEntryPoint
import com.tangem.domain.wallets.usecase.SelectWalletUseCase
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.tangempay.TangemPayConstants
import com.tangem.features.tangempay.components.TangemPayAllServicesItem
import com.tangem.features.tangempay.components.TangemPayOnboardingComponent
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.eligibility.TangemPayWalletSelectorComponent
import com.tangem.features.tangempay.model.transformers.TangemPayOnboardingButtonLoadingTransformer
import com.tangem.features.tangempay.ui.TangemPayOnboardingNavigation
import com.tangem.features.tangempay.ui.TangemPayOnboardingScreenState
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.deeplink.WalletDeepLinkActionTrigger
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.utils.transformer.update as transformerUpdate

@Stable
@ModelScoped
@Suppress("LongParameterList")
internal class TangemPayOnboardingModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analytics: AnalyticsEventHandler,
    private val router: Router,
    private val repository: OnboardingRepository,
    private val urlOpener: UrlOpener,
    private val eligibilityManager: TangemPayEligibilityManager,
    private val onboardingStarter: TangemPayOnboardingStarter,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val uiMessageSender: UiMessageSender,
    private val selectWalletUseCase: SelectWalletUseCase,
    private val walletDeepLinkActionTrigger: WalletDeepLinkActionTrigger,
    videoFactory: LoopingVideoController.Factory,
    private val issueMoneyAccount: IssueMoneyAccountUseCase,
) : Model(), TangemPayWalletSelectorComponent.Listener {

    private val params = paramsContainer.require<TangemPayOnboardingComponent.Params>()

    private val video = videoFactory.createPayBundleVideo(scope = modelScope)

    val videoState: StateFlow<LoopingVideoState> = video.state

    val bottomSheetNavigation: SlotNavigation<TangemPayOnboardingNavigation> = SlotNavigation()

    val uiState: StateFlow<TangemPayOnboardingScreenState>
        field = MutableStateFlow(getInitialState())

    private val starterMode = when (params) {
        is TangemPayOnboardingComponent.Params.ContinueOnboarding,
        is TangemPayOnboardingComponent.Params.HotWalletOnboarding,
        -> TangemPayOnboardingStarter.Mode.ContinueToKyc
        is TangemPayOnboardingComponent.Params.FromUsdAccountSell,
        is TangemPayOnboardingComponent.Params.Deeplink,
        is TangemPayOnboardingComponent.Params.FromBannerInSettings,
        is TangemPayOnboardingComponent.Params.FromAllServices,
        is TangemPayOnboardingComponent.Params.FromBannerOnMain,
        is TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink,
        -> TangemPayOnboardingStarter.Mode.StartOnboarding
    }

    private val entryChannel = when (params) {
        is TangemPayOnboardingComponent.Params.FromBannerOnMain -> TangemPayAnalyticsEvents.EntryChannel.BANNER
        is TangemPayOnboardingComponent.Params.FromBannerInSettings -> TangemPayAnalyticsEvents.EntryChannel.DETAILS
        is TangemPayOnboardingComponent.Params.Deeplink,
        is TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink,
        -> TangemPayAnalyticsEvents.EntryChannel.DEEPLINK
        is TangemPayOnboardingComponent.Params.FromAllServices -> TangemPayAnalyticsEvents.EntryChannel.ALL_SERVICES
        is TangemPayOnboardingComponent.Params.FromUsdAccountSell,
        is TangemPayOnboardingComponent.Params.ContinueOnboarding,
        is TangemPayOnboardingComponent.Params.HotWalletOnboarding,
        -> null
    }

    private val entryPoint = when (params) {
        is TangemPayOnboardingComponent.Params.FromBannerOnMain -> TangemPayEntryPoint.BANNER
        is TangemPayOnboardingComponent.Params.FromBannerInSettings -> TangemPayEntryPoint.DETAILS
        is TangemPayOnboardingComponent.Params.FromAllServices -> TangemPayEntryPoint.ALL_SERVICES
        is TangemPayOnboardingComponent.Params.Deeplink,
        is TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink,
        -> TangemPayEntryPoint.DEEPLINK
        is TangemPayOnboardingComponent.Params.FromUsdAccountSell,
        is TangemPayOnboardingComponent.Params.ContinueOnboarding,
        is TangemPayOnboardingComponent.Params.HotWalletOnboarding,
        -> null
    }

    /** The settings item and the All Services row are permanent entries, offered only to wallets not yet customers. */
    private val isPermanentEntry = params is TangemPayOnboardingComponent.Params.FromBannerInSettings ||
        params is TangemPayOnboardingComponent.Params.FromAllServices

    private val starterCallbacks = TangemPayOnboardingStarter.Callbacks(
        onLoadingChange = ::setButtonLoading,
        onExit = ::back,
        onWalletSelectorRequested = ::openWalletSelector,
        backStack = if (isPermanentEntry) BackStack.KeepUntilKyc else BackStack.Wallet,
    )

    init {
        analytics.sendScreenOpened(params, entryChannel, entryPoint)
        init()
    }

    private fun init() {
        modelScope.launch {
            when (params) {
                is TangemPayOnboardingComponent.Params.FromUsdAccountSell -> {
                    if (params.isResidencyApproved) {
                        activateUsdAccount(params.userWalletId)
                        return@launch
                    }
                    onboardingStarter.startOnboarding(
                        userWalletId = params.userWalletId,
                        campaignKey = null,
                        callbacks = TangemPayOnboardingStarter.Callbacks(
                            onLoadingChange = {},
                            onExit = ::back,
                            backStack = BackStack.KeepCaller,
                            onCustomerAlreadyApproved = ::activateUsdAccount,
                            onRetryableError = ::back,
                        ),
                    )
                }
                is TangemPayOnboardingComponent.Params.Deeplink -> {
                    repository.validateDeeplink(params.deeplink)
                        .onRight { isValid -> if (isValid) onDeeplinkValidated() else showNotAvailable() }
                        .onLeft { back() }
                }
                is TangemPayOnboardingComponent.Params.ContinueOnboarding -> {
                    onboardingStarter.openKyc(userWalletId = params.userWalletId, origin = params.kycOrigin)
                }
                is TangemPayOnboardingComponent.Params.HotWalletOnboarding -> {
                    onboardingStarter.startOnboarding(
                        userWalletId = params.userWalletId,
                        campaignKey = null,
                        callbacks = starterCallbacks,
                    )
                }
                is TangemPayOnboardingComponent.Params.FromBannerInSettings,
                is TangemPayOnboardingComponent.Params.FromAllServices,
                is TangemPayOnboardingComponent.Params.FromBannerOnMain,
                -> showOnboarding()
                is TangemPayOnboardingComponent.Params.MobileOnboardingDeeplink -> showOnboardingIfOfferAvailable()
            }
        }
    }

    private suspend fun activateUsdAccount(userWalletId: UserWalletId) {
        uiState.update { TangemPayOnboardingScreenState.IssuingUsdAccount }
        issueMoneyAccount(userWalletId = userWalletId, currency = MoneyAccountCurrency.USD).fold(
            ifLeft = { error ->
                back()
                if (error != IssueMoneyAccountError.UserCancelled) {
                    uiMessageSender.send(
                        DialogMessage(
                            title = resourceReference(R.string.common_something_went_wrong),
                            message = resourceReference(R.string.common_try_again_later),
                        ),
                    )
                }
            },
            ifRight = {
                router.replaceCurrent(
                    TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess(
                        product = TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess.Product.MONEY_ACCOUNT_USD,
                    ),
                )
            },
        )
    }

    private suspend fun showOnboarding() {
        uiState.update { state ->
            TangemPayOnboardingScreenState.Content(
                onBack = state.onBack,
                onTermsClick = ::onTermsClick,
                buttonConfig = TangemPayOnboardingScreenState.Content.ButtonConfig(
                    isLoading = false,
                    isTangemIconShown = hasCompatibleColdWallet(
                        eligibilityManager = eligibilityManager,
                        userWalletsListRepository = userWalletsListRepository,
                        shouldExcludePaeraCustomers = isPermanentEntry,
                    ),
                    onClick = ::onGetCardClick,
                ),
            )
        }
    }

    private fun showNotAvailable() {
        uiState.update { state -> TangemPayOnboardingScreenState.NotAvailable(onBack = state.onBack) }
    }

    private suspend fun onDeeplinkValidated() {
        if (userWalletsListRepository.userWalletsSync().isEmpty()) {
            router.replaceAll(TangemPayOnboardingFeatureEntry.TangemPayHotWalletOnboarding)
            return
        }
        showOnboardingIfOfferAvailable()
    }

    private suspend fun showOnboardingIfOfferAvailable() {
        val offerWalletsIds = eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = true)
        if (offerWalletsIds.isEmpty()) {
            TangemLogger.i("[TangemPay] Onboarding deeplink dropped: no wallet can take the offer")
            back()
        } else {
            showOnboarding()
        }
    }

    private fun showError() {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_try_again_later),
            ),
        )
    }

    private fun onTermsClick() {
        analytics.send(TangemPayAnalyticsEvents.ViewTermsClicked())
        urlOpener.openUrl(TangemPayConstants.termsAndLimitsLink())
    }

    private fun onGetCardClick() {
        analytics.send(TangemPayAnalyticsEvents.GetCardClicked(entryChannel = entryChannel))
        modelScope.launch {
            val walletsIds =
                eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = isPermanentEntry)
            when {
                params is TangemPayOnboardingComponent.Params.FromAllServices ->
                    proceedFromAllServices(offerWalletsIds = walletsIds)
                walletsIds.isEmpty() -> showError()
                else -> proceedWithWallets(walletsIds)
            }
        }
    }

    private suspend fun proceedWithWallets(walletsIds: List<UserWalletId>) {
        onboardingStarter.proceedWithWallets(
            walletsIds = walletsIds,
            mode = starterMode,
            campaignKey = null,
            callbacks = starterCallbacks,
        )
    }

    private suspend fun checkCustomerInfo(userWalletId: UserWalletId) {
        onboardingStarter.checkCustomerInfo(
            userWalletId = userWalletId,
            mode = starterMode,
            campaignKey = null,
            callbacks = starterCallbacks,
        )
    }

    private fun openWalletSelector(walletsIds: List<UserWalletId>, addedWalletsIds: Set<UserWalletId> = emptySet()) {
        analytics.send(TangemPayAnalyticsEvents.ChooseWalletPopup())
        bottomSheetNavigation.activate(TangemPayOnboardingNavigation.WalletSelector(walletsIds, addedWalletsIds))
    }

    private suspend fun proceedFromAllServices(offerWalletsIds: List<UserWalletId>) {
        val compatibleWalletsIds = eligibilityManager.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
        val addedWalletsIds = compatibleWalletsIds.toSet() - offerWalletsIds.toSet()
        val singleWalletId = compatibleWalletsIds.singleOrNull()
        when {
            compatibleWalletsIds.isEmpty() -> showError()
            singleWalletId == null -> openWalletSelector(
                walletsIds = offerWalletsIds,
                addedWalletsIds = addedWalletsIds,
            )
            singleWalletId in addedWalletsIds -> openAddedWallet(singleWalletId)
            else -> checkCustomerInfo(singleWalletId)
        }
    }

    private fun back() {
        router.pop()
    }

    fun setVideoRunning(isRunning: Boolean) {
        video.setRunning(isRunning = isRunning)
    }

    override fun onDestroy() {
        video.release()
        super.onDestroy()
    }

    private fun getInitialState(): TangemPayOnboardingScreenState {
        return TangemPayOnboardingScreenState.Loading(onBack = ::back)
    }

    override fun onWalletSelected(userWalletId: UserWalletId) {
        bottomSheetNavigation.dismiss()
        modelScope.launch { checkCustomerInfo(userWalletId) }
    }

    override fun onAddedWalletSelected(userWalletId: UserWalletId) {
        bottomSheetNavigation.dismiss()
        modelScope.launch { openAddedWallet(userWalletId) }
    }

    /** An approved customer finds the payment account on the wallet's Main; any other one is still in KYC. */
    private suspend fun openAddedWallet(userWalletId: UserWalletId) {
        setButtonLoading(isLoading = true)
        val customerInfo = repository.getCustomerInfo(userWalletId = userWalletId).getOrElse { error ->
            TangemLogger.e("[TangemPay] Failed to get customer info of an added wallet: ${error.errorCode}")
            setButtonLoading(isLoading = false)
            showError()
            return
        }
        if (customerInfo.kycStatus == KycStatus.APPROVED) {
            openWalletMain(userWalletId)
        } else {
            router.replaceCurrent(
                KycFeatureEntry(
                    userWalletId = userWalletId,
                    origin = KycOrigin(source = KycSource.ONBOARDING, kycCase = null),
                ),
            )
        }
    }

    private suspend fun openWalletMain(userWalletId: UserWalletId) {
        selectWalletUseCase(userWalletId).onLeft { error ->
            TangemLogger.e("[TangemPay] Failed to select an added wallet: $error")
            setButtonLoading(isLoading = false)
            showError()
            return
        }
        router.popTo(
            route = WalletFeatureEntry,
            onComplete = { walletDeepLinkActionTrigger.selectWallet(userWalletId) },
        )
    }

    private fun setButtonLoading(isLoading: Boolean) {
        uiState.transformerUpdate(TangemPayOnboardingButtonLoadingTransformer(isLoading = isLoading))
    }

    override fun onWalletSelectorDismiss() {
        bottomSheetNavigation.dismiss()
    }
}

private fun AnalyticsEventHandler.sendScreenOpened(
    params: TangemPayOnboardingComponent.Params,
    entryChannel: TangemPayAnalyticsEvents.EntryChannel?,
    entryPoint: TangemPayEntryPoint?,
) {
    if (params !is TangemPayOnboardingComponent.Params.FromUsdAccountSell) {
        send(TangemPayAnalyticsEvents.ActivationScreenOpened(entryChannel = entryChannel, entryPoint = entryPoint))
    }
    if (params is TangemPayOnboardingComponent.Params.FromAllServices &&
        params.item == TangemPayAllServicesItem.USD_ACCOUNT
    ) {
        send(
            TangemPayAnalyticsEvents.UsdAccountOnboardingScreenOpened(
                source = AnalyticsParam.ScreensSources.AllServices,
            ),
        )
    }
}