package com.tangem.feature.wallet.child.wallet.model

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.deeplink.DeeplinkLauncher
import com.tangem.core.navigation.notifications.SystemNotificationsStateProvider
import com.tangem.core.ui.extensions.UserInteractionTracker
import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.addressbook.usecase.SyncAddressBooksUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.apptheme.GetAppThemeModeUseCase
import com.tangem.domain.apptheme.model.AppThemeMode
import com.tangem.domain.assetsdiscovery.usecase.StartAssetsDiscoveryUseCase
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.polling.JointAccountPollingCoordinator
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.marketing.WarmUpMarketingCampaignsUseCase
import com.tangem.domain.mcp.McpRequestService
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.*
import com.tangem.domain.notifications.GetIsHuaweiDeviceWithoutGoogleServicesUseCase
import com.tangem.domain.notifications.repository.NotificationsRepository
import com.tangem.domain.onboarding.repository.OnboardingRepository as WalletOnboardingRepository
import com.tangem.domain.moneyaccount.usecase.FetchTangemPayAccountStatusesUseCase
import com.tangem.domain.pushnotificationpreferences.PreloadWalletPushNotificationPreferencesUseCase
import com.tangem.domain.qrscanning.models.ClassifiedQrContent
import com.tangem.domain.qrscanning.models.QrResultSource
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.AccountType
import com.tangem.domain.qrscanning.models.QrSendTarget
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.domain.qrscanning.usecases.ListenToQrScanningUseCase
import com.tangem.domain.qrscanning.usecases.ResolveQrSendTargetsUseCase
import com.tangem.domain.settings.*
import com.tangem.domain.tokens.RefreshMultiCurrencyWalletQuotesUseCase
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.walletconnect.WcPairService
import com.tangem.domain.walletconnect.model.WcPairRequest
import com.tangem.domain.wallets.usecase.*
import com.tangem.domain.yield.supply.usecase.YieldSupplyApyUpdateUseCase
import com.tangem.feature.wallet.child.wallet.model.intents.WalletClickIntents
import com.tangem.feature.wallet.presentation.router.InnerWalletRouter
import com.tangem.feature.wallet.presentation.wallet.analytics.WalletScreenAnalyticsEvent
import com.tangem.feature.wallet.presentation.wallet.analytics.utils.SelectedWalletAnalyticsSender
import com.tangem.feature.wallet.presentation.wallet.analytics.utils.WalletTangemPayAnalyticsEventSender
import com.tangem.feature.wallet.presentation.wallet.domain.OnrampStatusFactory
import com.tangem.feature.wallet.presentation.wallet.domain.ShtorkaAutoOpenController
import com.tangem.feature.wallet.presentation.wallet.domain.ShtorkaAutoOpenTrigger
import com.tangem.feature.wallet.presentation.wallet.domain.WalletContentFetcher
import com.tangem.feature.wallet.presentation.wallet.domain.WalletImageResolver
import com.tangem.feature.wallet.presentation.wallet.domain.WalletNameMigrationUseCase
import com.tangem.feature.wallet.presentation.wallet.domain.YieldModePromoTrigger
import com.tangem.feature.wallet.presentation.wallet.loaders.WalletScreenContentLoader
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletAlertUM
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletDialogConfig
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletEvent
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletEvent.DemonstrateWalletsScrollPreview.Direction
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletScreenState
import com.tangem.feature.wallet.presentation.wallet.state.transformers.*
import com.tangem.feature.wallet.presentation.wallet.state.utils.WalletEventSender
import com.tangem.feature.wallet.presentation.wallet.ui.components.tangempay.KycRejectedCallbacks
import com.tangem.feature.wallet.presentation.wallet.utils.ScreenLifecycleProvider
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.features.biometry.AskBiometryComponent
import com.tangem.features.feed.v2.FeedV2Component
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacks
import com.tangem.features.moneyaccount.main.component.MoneyAccountActivationComponent
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.survey.NativeSurveyInviteTrigger
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.features.wallet.deeplink.WalletDeepLinkActionListener
import com.tangem.utils.Provider
import com.tangem.utils.coroutines.*
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

@Suppress("LongParameterList", "LargeClass")
@OptIn(ExperimentalCoroutinesApi::class)
@Stable
@ModelScoped
internal class WalletModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val stateHolder: WalletStateController,
    private val clickIntents: WalletClickIntents,
    private val walletEventSender: WalletEventSender,
    private val walletsUpdateActionResolver: WalletsUpdateActionResolver,
    private val walletScreenContentLoader: WalletScreenContentLoader,
    private val getSelectedWalletUseCase: GetSelectedWalletUseCase,
    private val appTxHistoryFetcher: AppTxHistoryFetcher,
    private val getWalletsUseCase: GetWalletsUseCase,
    private val shouldShowAskBiometryUseCase: ShouldShowAskBiometryUseCase,
    private val shouldShowMarketsTooltipUseCase: ShouldShowMarketsTooltipUseCase,
    private val setWalletFirstTimeUsageUseCase: SetWalletFirstTimeUsageUseCase,
    private val canUseBiometryUseCase: CanUseBiometryUseCase,
    private val isWalletsScrollPreviewEnabled: IsWalletsScrollPreviewEnabled,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val selectedWalletAnalyticsSender: SelectedWalletAnalyticsSender,
    private val walletNameMigrationUseCase: WalletNameMigrationUseCase,
    private val preloadWalletPushNotificationPreferencesUseCase: PreloadWalletPushNotificationPreferencesUseCase,
    private val refreshMultiCurrencyWalletQuotesUseCase: RefreshMultiCurrencyWalletQuotesUseCase,
    private val walletImageResolver: WalletImageResolver,
    private val onrampStatusFactory: OnrampStatusFactory,
    private val analyticsEventsHandler: AnalyticsEventHandler,
    private val walletContentFetcher: WalletContentFetcher,
    private val walletDeepLinkActionListener: WalletDeepLinkActionListener,
    private val notificationsRepository: NotificationsRepository,
    private val applyPushNotificationFirstActivationUseCase: ApplyPushNotificationFirstActivationUseCase,
    private val systemNotificationsStateProvider: SystemNotificationsStateProvider,
    private val getIsHuaweiDeviceWithoutGoogleServicesUseCase: GetIsHuaweiDeviceWithoutGoogleServicesUseCase,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val yieldSupplyApyUpdateUseCase: YieldSupplyApyUpdateUseCase,
    private val yieldModePromoTrigger: YieldModePromoTrigger,
    private val nativeSurveyInviteTrigger: NativeSurveyInviteTrigger,
    private val walletOnboardingRepository: WalletOnboardingRepository,
    private val getAppThemeModeUseCase: GetAppThemeModeUseCase,
    private val trackingContextProxy: TrackingContextProxy,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier,
    private val jointAccountPollingCoordinator: JointAccountPollingCoordinator,
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val bindRefcodeWithWalletUseCase: BindRefcodeWithWalletUseCase,
    private val appsFlyerRepository: AppsFlyerRepository,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val getWalletIconUseCase: GetWalletIconUseCase,
    private val listenToQrScanningUseCase: ListenToQrScanningUseCase,
    private val wcPairService: WcPairService,
    private val mcpRequestService: McpRequestService,
    private val allServicesFeatureToggles: AllServicesFeatureToggles,
    private val resolveQrSendTargetsUseCase: ResolveQrSendTargetsUseCase,
    private val deeplinkLauncher: DeeplinkLauncher,
    private val fetchTangemPayAccountStatusesUseCase: FetchTangemPayAccountStatusesUseCase,
    private val uiMessageSender: UiMessageSender,
    private val startAssetsDiscoveryUseCase: StartAssetsDiscoveryUseCase,
    private val syncAddressBooksUseCase: SyncAddressBooksUseCase,
    private val warmUpMarketingCampaignsUseCase: WarmUpMarketingCampaignsUseCase,
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase,
    private val getCompletedBackupsUseCase: GetCompletedBackupsUseCase,
    private val walletTangemPayAnalyticsEventSender: WalletTangemPayAnalyticsEventSender,
    shtorkaAutoOpenTriggerFactory: ShtorkaAutoOpenTrigger.Factory,
    val screenLifecycleProvider: ScreenLifecycleProvider,
    val innerWalletRouter: InnerWalletRouter,
) : Model(), FeedV2Component.ModelCallback {

    val askBiometryModelCallbacks = AskBiometryModelCallbacks()
    val tangemPayKycRejectedCallbacks = TangemPayKycRejectedCallbacks()
    val tangemPayAccountsBlockCallback = TangemPayAccountsBlockCallback()
    val moneyAccountActivationCallback = MoneyAccountActivationCallback()
    val askForPushNotificationsModelCallbacks = AskForPushNotificationsCallbacks()
    val uiState: StateFlow<WalletScreenState> = stateHolder.uiState

    private val walletsUpdateJobHolder = JobHolder()
    private val refreshWalletJobHolder = JobHolder()

    private var shouldRefreshWallet = false
    private val expressTxStatusTaskScheduler = SingleTaskScheduler<Unit>()

    private val refreshedYieldSupplyApy = modelScope.async(dispatchers.default) { yieldSupplyApyUpdateUseCase() }
    private val isSurfaceBusy = MutableStateFlow(false)
    private val isDialogShown = MutableStateFlow(false)
    private val isDialogPending = MutableStateFlow(false)
    private val hasUserInteracted = MutableStateFlow(false)
    val userInteractionTracker = object : UserInteractionTracker {
        override fun onUserInteraction() {
            hasUserInteracted.value = true
        }
    }

    val shtorkaAutoOpen: ShtorkaAutoOpenController = shtorkaAutoOpenTriggerFactory.create(
        scope = modelScope,
        isScreenBusy = combine(
            flow = screenLifecycleProvider.isBackgroundState,
            flow2 = isDialogShown,
            flow3 = isDialogPending,
            flow4 = uiState.map { state -> state.shouldShowMarketsOnboarding },
        ) { isBackground, isDialogShown, isDialogPending, isTooltipShown ->
            isBackground || isDialogShown || isDialogPending || isTooltipShown
        },
    )

    init {
        trackScreenOpened()

        suggestToOpenMarkets()

        maybeMigrateNames()
        maybeSetWalletFirstTimeUsage()
        preloadPushNotificationPreferences()
        warmUpMarketingCampaigns()
        subscribeToUserWalletsUpdates()
        subscribeOnBalanceHiding()
        subscribeOnSelectedWalletFlow()
        subscribeToScreenBackgroundState()
        restoreTrackingContextOnResume()
        subscribeOnPushNotificationsPermission()
        subscribeTangemPayOnWalletState()
        walletTangemPayAnalyticsEventSender.observeSelectedWallet(modelScope)
        subscribeJointAccountPolling()
        subscribeToTangemPayTransactionDeepLink()
        subscribeToMainScreenQrScanning()
        applyPushFirstActivationIfNeeded()
        applyPendingAssetsDiscovery()
        syncAddressBooks()

        clickIntents.initialize(innerWalletRouter, modelScope)

        modelScope.launch {
            bindRefcodeWithWalletUseCase.retry()
                .onLeft { TangemLogger.e("Failed to bind refcode with wallets: $it") }
        }
    }

    fun onResume() {
        suggestToEnableBiometrics()
        suggestToOpenMarketsOnResume()
        walletTangemPayAnalyticsEventSender.onResume()
    }

    fun onDialogSlotChange(isShown: Boolean) {
        isDialogShown.value = isShown
        if (isShown) isSurfaceBusy.value = true
    }

    override fun onContentUsed() {
        shtorkaAutoOpen.onShtorkaUsed()
    }

    private suspend fun activateDialogAfterDelay(config: WalletDialogConfig) {
        isDialogPending.value = true
        try {
            delay(timeMillis = 1_800)
            innerWalletRouter.dialogNavigation.activate(configuration = config)
        } finally {
            isDialogPending.value = false
        }
    }

    private fun suggestToOpenMarketsOnResume() {
        modelScope.launch {
            if (shouldShowMarketsTooltipUseCase()) {
                stateHolder.update {
                    it.copy(shouldShowMarketsOnboarding = true)
                }
            }
        }
    }

    private fun maybeMigrateNames() {
        modelScope.launch {
            walletNameMigrationUseCase()
        }
    }

    private fun warmUpMarketingCampaigns() {
        modelScope.launch(dispatchers.io) {
            warmUpMarketingCampaignsUseCase()
        }
    }

    private fun preloadPushNotificationPreferences() {
        getWalletsUseCase()
            .map { wallets -> wallets.map(UserWallet::walletId) }
            .distinctUntilChanged()
            .onEach { walletIds ->
                walletIds.forEach { walletId ->
                    modelScope.launch { preloadWalletPushNotificationPreferencesUseCase(walletId) }
                }
            }
            .launchIn(modelScope)
    }

    private fun maybeSetWalletFirstTimeUsage() {
        modelScope.launch {
            setWalletFirstTimeUsageUseCase()
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        stateHolder.clear()
        walletScreenContentLoader.cancelAll()
    }

    private fun suggestToEnableBiometrics() {
        modelScope.launch(dispatchers.main) {
            if (shouldShowAskBiometryBottomSheet()) {
                isSurfaceBusy.value = true
                activateDialogAfterDelay(WalletDialogConfig.AskForBiometry)
            }
        }
    }

    /** The Yield Mode promo goes first; the survey invitation gets the slot only if the promo leaves it free. */
    fun suggestPromoSheet() {
        modelScope.launch {
            val userWallet = userWalletsListRepository.selectedUserWalletSync() ?: return@launch
            val userWalletId = userWallet.walletId
            val offer = yieldModePromoTrigger.findOffer(
                userWalletId = userWalletId,
                yieldSupplyApy = refreshedYieldSupplyApy::await,
                isSurfaceBusy = isSurfaceBusy,
                isBusyOutsideSlot = { isBottomSheetExpectedOutsideSlot(userWallet) },
                interruptions = merge(
                    screenLifecycleProvider.isBackgroundState.filter { it },
                    userWalletsListRepository.selectedUserWallet.map { it?.walletId }.filter { it != userWalletId },
                    hasUserInteracted.filter { it },
                ).map {},
            )

            if (offer != null) innerWalletRouter.dialogNavigation.activate(WalletDialogConfig.YieldModePromo(offer))
            // Checked after a shown promo too: the busy surface uses up the survey's one check of the launch
            suggestSurveyInvite(userWallet)
        }
    }

    private suspend fun suggestSurveyInvite(userWallet: UserWallet) {
        val isSlotTaken = suspend {
            isBottomSheetExpectedOutsideSlot(userWallet) ||
                walletDeepLinkActionListener.isOpenedByLinkOrPush.value ||
                isSurfaceBusy.value ||
                screenLifecycleProvider.isBackgroundState.value ||
                userWalletsListRepository.selectedUserWallet.value?.walletId != userWallet.walletId
        }
        val invite = nativeSurveyInviteTrigger.findInvite(userWallet, isSlotTaken) ?: return
        if (isSlotTaken()) return

        innerWalletRouter.dialogNavigation.activate(WalletDialogConfig.SurveyInvite(invite))
    }

    /** The finish activation sheet of a hot wallet without a backup and the interrupted backup dialog skip the slot. */
    private suspend fun isBottomSheetExpectedOutsideSlot(userWallet: UserWallet): Boolean {
        val isActivationExpected = userWallet is UserWallet.Hot && !isWalletBackedUpUseCase(userWallet)
        return isActivationExpected || walletOnboardingRepository.getUnfinishedFinalizeOnboarding() != null
    }

    private fun suggestToOpenMarkets() {
        modelScope.launch {
            withContext(dispatchers.io) { delay(timeMillis = 1_800) }

            if (shouldShowMarketsTooltipUseCase()) {
                stateHolder.update {
                    it.copy(shouldShowMarketsOnboarding = true)
                }
            }
        }
    }

    private fun trackScreenOpened() {
        modelScope.launch {
            userWalletsListRepository
                .selectedUserWalletSync()
                ?.let { selectedWallet ->
                    val hasMobileWallet = userWalletsListRepository.userWalletsSync()
                        .any { it is UserWallet.Hot }

                    val accountList = if (isAccountsModeEnabledUseCase.invokeSync()) {
                        singleAccountListSupplier(selectedWallet.walletId).first()
                    } else {
                        null
                    }
                    val jointAccountsCounts = if (accountList != null) loadJointAccountsCounts(accountList) else null
                    val result = getAppThemeModeUseCase().firstOrNull()
                    val theme = result?.getOrElse { AppThemeMode.FOLLOW_SYSTEM } ?: AppThemeMode.FOLLOW_SYSTEM
                    val appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }.code
                    analyticsEventsHandler.send(
                        WalletScreenAnalyticsEvent.MainScreen.ScreenOpened(
                            hasMobileWallet = hasMobileWallet,
                            accountsCount = accountList?.personalAccountsCount(),
                            jointAccountsCounts = jointAccountsCounts,
                            isBackedUp = isWalletBackedUpUseCase(selectedWallet),
                            completedBackups = getCompletedBackupsUseCase(selectedWallet),
                            theme = theme.value,
                            isImported = selectedWallet.isImported(),
                            referralId = appsFlyerRepository.getConversionData()?.refcode,
                            appCurrency = appCurrency,
                        ),
                    )
                }
        }
    }

    /**
     * The joint list can replay a cache older than [accountList] while its refresh runs, so it is awaited until it
     * holds every listed joint account; without any there is nothing to wait for
     */
    private suspend fun loadJointAccountsCounts(
        accountList: AccountList,
    ): WalletScreenAnalyticsEvent.MainScreen.ScreenOpened.JointAccountsCounts? {
        val listedIds = accountList.listedJointAccountIds()
        val jointAccounts = if (listedIds.isEmpty()) {
            emptyList()
        } else {
            withTimeoutOrNull(JOINT_ACCOUNTS_WAIT_MILLIS.milliseconds) {
                jointAccountListSupplier(accountList.userWalletId).first { jointAccounts ->
                    val loadedIds = jointAccounts.mapTo(mutableSetOf()) { it.cryptoAccountId.lowercase() }
                    loadedIds.containsAll(listedIds)
                }
            } ?: return null
        }

        return jointAccountsCounts(accountList = accountList, jointAccounts = jointAccounts)
    }

    private suspend fun shouldShowAskBiometryBottomSheet(): Boolean {
        return userWalletsListRepository.userWalletsSync().any { it is UserWallet.Cold } &&
            shouldShowAskBiometryUseCase() &&
            canUseBiometryUseCase()
    }

    private fun subscribeToUserWalletsUpdates() = channelFlow<Unit> {
        val firstWalletsUseCaseEmit = MutableStateFlow(false)
        suspend fun waitFirstWalletsUseCaseEmit() = firstWalletsUseCaseEmit.filter { it }.first()

        // deepLinkActionFlow must wait for fist getWalletsUseCase() emit to correct handle Action.InitializeWallets
        walletDeepLinkActionListener.selectWalletFlow
            .onEach { waitFirstWalletsUseCaseEmit() }
            .onEach(::selectWalletById)
            .launchIn(this)

        getWalletsUseCase()
            .conflate()
            .distinctUntilChanged()
            .map { userWallets ->
                walletsUpdateActionResolver.resolve(
                    wallets = userWallets,
                    currentState = stateHolder.value,
                )
            }
            .onEach(::updateWallets)
            .onEach { firstWalletsUseCaseEmit.update { true } }
            .launchIn(this)
        awaitClose()
    }
        .flowOn(dispatchers.default)
        .launchIn(modelScope)
        .saveIn(walletsUpdateJobHolder)

    private fun subscribeOnBalanceHiding() {
        getBalanceHidingSettingsUseCase()
            .conflate()
            .distinctUntilChanged()
            .onEach {
                stateHolder.update(transformer = UpdateBalanceHidingModeTransformer(it.isBalanceHidden))
            }
            .flowOn(dispatchers.main)
            .launchIn(modelScope)
    }

    private fun subscribeOnPushNotificationsPermission() {
        modelScope.launch {
            val shouldAskNotificationPermissionsViaBs = notificationsRepository.shouldAskNotificationPermissionsViaBs()
            val shouldShow = notificationsRepository.shouldShowSubscribeOnNotificationsAfterUpdate()
            val isHuaweiDevice = getIsHuaweiDeviceWithoutGoogleServicesUseCase()
            TangemLogger.d(
                "push BS afterUpdate: $shouldShow," +
                    "isHuaweiDevice $isHuaweiDevice",
            )
            if (!shouldAskNotificationPermissionsViaBs) {
                notificationsRepository.setShouldAskNotificationPermissionsViaBs(true)
                return@launch
            }

            if (!shouldShow) {
                return@launch
            }

            isSurfaceBusy.value = true
            activateDialogAfterDelay(WalletDialogConfig.AskForPushNotifications)
        }
    }

    // It's okay here because we need to be able to observe the selected wallet changes
    @Suppress("DEPRECATION")
    private fun subscribeOnSelectedWalletFlow() {
        getSelectedWalletUseCase().onRight { walletFlow ->
            walletFlow
                .conflate()
                .distinctUntilChanged()
                .onEach { selectedWallet ->
                    trackingContextProxy.setContext(selectedWallet)
                    val historyFetch = TxHistoryFetchTrigger.WalletSelected(selectedWallet.walletId)
                    appTxHistoryFetcher.invoke(historyFetch)

                    if (selectedWallet.isMultiCurrency) {
                        selectedWalletAnalyticsSender.send(selectedWallet)
                    }

                    subscribeOnExpressTransactionsUpdates(selectedWallet)
                }
                .flowOn(dispatchers.main)
                .launchIn(modelScope)
        }
    }

    private fun selectWalletById(selectedWalletId: UserWalletId) {
        val currentWalletId = stateHolder.getSelectedWalletId()

        if (currentWalletId == selectedWalletId) return

        val currentIndex = stateHolder.getWalletIndexByWalletId(userWalletId = currentWalletId) ?: return
        val newIndex = stateHolder.getWalletIndexByWalletId(userWalletId = selectedWalletId) ?: return

        scrollToWallet(prevIndex = currentIndex, newIndex = newIndex) {
            stateHolder.update { it.copy(selectedWalletIndex = newIndex) }
        }
    }

    // We need to update the current wallet quotes if the application was in the background for more than 10 seconds
    // and then returned to the foreground
    private fun subscribeToScreenBackgroundState() {
        screenLifecycleProvider.isBackgroundState
            .onEach { isBackground ->
                refreshWalletJobHolder.cancel()
                when {
                    isBackground -> needToRefreshTimer()
                    shouldRefreshWallet && !isBackground -> {
                        triggerRefreshWalletQuotes()
                    }
                }
            }
            .launchIn(modelScope)
    }

    // Screens opened over the main one push their own tracking context and pop it on destroy, which can leave
    // another wallet's context or none at all. Decompose destroys them before resuming this screen.
    private fun restoreTrackingContextOnResume() {
        screenLifecycleProvider.isBackgroundState
            .filterNot { isBackground -> isBackground }
            .mapNotNull { userWalletsListRepository.selectedUserWallet.value }
            .onEach { selectedWallet -> trackingContextProxy.setContext(selectedWallet) }
            .launchIn(modelScope)
    }

    /**
     * The backend won't silent-push joint-account state changes (a slot filling, activation, an operation awaiting
     * a co-signature), so while the main screen is in the foreground, the selected wallet's joint account gets a
     * 5-second poll to keep it fresh — the current status can't tell us whether it's stale, so it isn't used to
     * gate this. Only the selected wallet is polled, since it's the only one actually visible in the pager. The
     * coordinator paces itself — this only decides which wallet (if any) to collect for. A wallet selected for the
     * first time is fetched at once: nothing else refreshes its joint accounts on a switch.
     */
    private fun subscribeJointAccountPolling() {
        combine(
            flow = screenLifecycleProvider.isBackgroundState,
            flow2 = uiState.mapNotNull { it.wallets.getOrNull(it.selectedWalletIndex)?.walletCardState?.id }
                .distinctUntilChanged(),
            flow3 = multiAccountStatusListSupplier(),
            transform = ::jointPollingTarget,
        )
            .distinctUntilChanged()
            .flatMapLatest { walletId ->
                if (walletId != null) {
                    jointAccountPollingCoordinator.poll(walletId = walletId, isFirstFetchImmediate = true)
                } else {
                    emptyFlow()
                }
            }
            .launchIn(modelScope)
    }

    private fun subscribeOnExpressTransactionsUpdates(userWallet: UserWallet) {
        if (!userWallet.isMultiCurrency) {
            expressTxStatusTaskScheduler.cancelTask()
            expressTxStatusTaskScheduler.scheduleTask(
                modelScope,
                PeriodicTask(
                    delay = EXPRESS_STATUS_UPDATE_DELAY,
                    task = {
                        runSuspendCatching {
                            onrampStatusFactory.updateOnrmapTransactionStatuses(userWallet)
                        }
                    },
                    onSuccess = { /* no-op */ },
                    onError = { /* no-op */ },
                ),
            )
        }
    }

    private fun subscribeTangemPayOnWalletState() {
        combine(
            flow = screenLifecycleProvider.isBackgroundState,
            flow2 = uiState
                .mapNotNull { it.wallets.getOrNull(it.selectedWalletIndex)?.walletCardState?.id }
                .distinctUntilChanged(),
            transform = ::Pair,
        ).onEach { (inBackground, userWalletId) ->
            if (inBackground) return@onEach
            fetchTangemPayAccountStatusesUseCase(userWalletId)
        }.launchIn(modelScope)
    }

    private fun needToRefreshTimer() {
        modelScope.launch {
            delay(REFRESH_WALLET_BACKGROUND_TIMER_MILLIS)
            shouldRefreshWallet = true
        }.saveIn(refreshWalletJobHolder)
    }

    private fun triggerRefreshWalletQuotes() {
        shouldRefreshWallet = false
        val state = stateHolder.uiState.value
        val wallet = state.wallets.getOrNull(state.selectedWalletIndex) ?: return
        modelScope.launch {
            awaitAll(
                async {
                    refreshMultiCurrencyWalletQuotesUseCase(wallet.walletCardState.id).getOrElse {
                        TangemLogger.e("Failed to refreshMultiCurrencyWalletQuotesUseCase $it")
                    }
                },
                async {
                    getWalletsUseCase.invokeSync()
                        .firstOrNull { it.walletId == wallet.walletCardState.id }
                        ?.let(::subscribeOnExpressTransactionsUpdates)
                },
            )
        }.saveIn(refreshWalletJobHolder)
    }

    private suspend fun updateWallets(action: WalletsUpdateActionResolver.Action) {
        when (action) {
            is WalletsUpdateActionResolver.Action.InitializeWallets -> initializeWallets(action)
            is WalletsUpdateActionResolver.Action.ReinitializeNewWallet -> reinitializeNewWallet(action)
            is WalletsUpdateActionResolver.Action.ReinitializeWallets -> reinitializeWallets(action)
            is WalletsUpdateActionResolver.Action.AddWallet -> addWallet(action)
            is WalletsUpdateActionResolver.Action.DeleteWallet -> deleteWallet(action)
            is WalletsUpdateActionResolver.Action.UnlockWallet -> unlockWallet(action)
            is WalletsUpdateActionResolver.Action.UpdateWalletCardCount -> {
                // refresh loader to use actual user wallet
                walletScreenContentLoader.load(
                    userWallet = action.selectedWallet,
                    isRefresh = true,
                    coroutineScope = modelScope,
                )

                stateHolder.update(
                    transformer = UpdateWalletCardsCountTransformer(
                        userWallet = action.selectedWallet,
                        walletImageResolver = walletImageResolver,
                    ),
                )
            }
            is WalletsUpdateActionResolver.Action.RenameWallets -> {
                stateHolder.update(transformer = RenameWalletsTransformer(renamedWallets = action.renamedWallets))
            }
            is WalletsUpdateActionResolver.Action.ReloadWallets -> {
                reloadWarnings(action)
            }
            is WalletsUpdateActionResolver.Action.ReorderWallets -> reorderWallets(action)
            WalletsUpdateActionResolver.Action.EmptyWallets -> {
                TangemLogger.w("Wallets list is empty!")
            }
            is WalletsUpdateActionResolver.Action.Unknown -> {
                TangemLogger.w("Unable to perform action: $action")
            }
        }
    }

    private fun reorderWallets(action: WalletsUpdateActionResolver.Action.ReorderWallets) {
        val currentWalletId = stateHolder.getSelectedWalletId()
        val currentIndex = stateHolder.getWalletIndexByWalletId(userWalletId = currentWalletId)

        stateHolder.update(
            transformer = ReorderWalletsTransformer(
                wallets = action.wallets,
            ),
        )

        val newIndex = stateHolder.getWalletIndexByWalletId(userWalletId = currentWalletId)

        if (currentIndex != null && newIndex != null && currentIndex != newIndex) {
            scrollToWallet(prevIndex = currentIndex, newIndex = newIndex) {
                stateHolder.update { it.copy(selectedWalletIndex = newIndex) }
            }
        }
    }

    private fun reloadWarnings(action: WalletsUpdateActionResolver.Action.ReloadWallets) {
        action.wallets.forEach { userWallet ->
            walletScreenContentLoader.load(
                userWallet = userWallet,
                coroutineScope = modelScope,
                isRefresh = true,
            )
        }
    }

    private suspend fun initializeWallets(action: WalletsUpdateActionResolver.Action.InitializeWallets) {
        stateHolder.update(
            transformer = InitializeWalletsTransformer(
                selectedWalletIndex = action.selectedWalletIndex,
                wallets = action.wallets,
                clickIntents = clickIntents,
                walletImageResolver = walletImageResolver,
                getWalletIconUseCase = getWalletIconUseCase,
                isAllServicesEnabled = allServicesFeatureToggles.isAllServicesEnabled,
            ),
        )

        walletScreenContentLoader.load(
            userWallet = action.selectedWallet,
            coroutineScope = modelScope,
        )

        fetchWalletContent(userWallet = action.selectedWallet)

        val otherWallets = action.wallets.minus(action.selectedWallet)

        otherWallets.forEach { userWallet ->
            modelScope.launch { walletContentFetcher(userWalletId = userWallet.walletId) }
        }

        if (action.wallets.size > 1 && isWalletsScrollPreviewEnabled()) {
            val direction = if (action.selectedWalletIndex == action.wallets.lastIndex) {
                Direction.RIGHT
            } else {
                Direction.LEFT
            }

            demonstrateWalletsScrollPreview(direction = direction)
        }
    }

    private fun reinitializeNewWallet(action: WalletsUpdateActionResolver.Action.ReinitializeNewWallet) {
        walletScreenContentLoader.cancel(action.prevWalletId)

        walletScreenContentLoader.load(
            userWallet = action.selectedWallet,
            coroutineScope = modelScope,
        )

        fetchWalletContent(userWallet = action.selectedWallet)

        stateHolder.update(
            ReinitializeNewWalletTransformer(
                prevWalletId = action.prevWalletId,
                newUserWallet = action.selectedWallet,
                clickIntents = clickIntents,
                walletImageResolver = walletImageResolver,
                getWalletIconUseCase = getWalletIconUseCase,
            ),
        )
    }

    private fun reinitializeWallets(action: WalletsUpdateActionResolver.Action.ReinitializeWallets) {
        action.wallets.forEach { userWallet ->
            walletScreenContentLoader.cancel(userWallet.walletId)

            walletScreenContentLoader.load(
                userWallet = userWallet,
                coroutineScope = modelScope,
            )

            fetchWalletContent(userWallet = userWallet)

            stateHolder.update(
                ReinitializeWalletTransformer(
                    userWallet = userWallet,
                    clickIntents = clickIntents,
                    walletImageResolver = walletImageResolver,
                    getWalletIconUseCase = getWalletIconUseCase,
                ),
            )
        }
    }

    private fun addWallet(action: WalletsUpdateActionResolver.Action.AddWallet) {
        // Force update: a re-added wallet reuses the same id, so a stale (completed) fetch job from a previous
        // session would otherwise make the fetcher skip loading, leaving the screen stuck on infinite loading.
        fetchWalletContent(userWallet = action.selectedWallet, forceUpdate = true)

        stateHolder.update(
            AddWalletTransformer(
                userWallet = action.selectedWallet,
                clickIntents = clickIntents,
                walletImageResolver = walletImageResolver,
                getWalletIconUseCase = getWalletIconUseCase,
            ),
        )

        walletScreenContentLoader.load(
            userWallet = action.selectedWallet,
            coroutineScope = modelScope,
        )

        scrollToWallet(prevIndex = action.prevWalletIndex, newIndex = action.selectedWalletIndex) {
            stateHolder.update {
                it.copy(selectedWalletIndex = action.selectedWalletIndex)
            }
        }

        applyPushFirstActivationIfNeeded()
    }

    private fun deleteWallet(action: WalletsUpdateActionResolver.Action.DeleteWallet) {
        walletScreenContentLoader.cancel(action.deletedWalletId)

        walletScreenContentLoader.load(
            userWallet = action.selectedWallet,
            coroutineScope = modelScope,
        )

        val newSelectedWalletIndex = if (action.selectedWalletIndex - action.deletedWalletIndex == 1) {
            action.deletedWalletIndex
        } else {
            action.selectedWalletIndex
        }

        scrollToWallet(
            prevIndex = action.deletedWalletIndex,
            newIndex = action.selectedWalletIndex,
            onConsume = {
                updateStateByDeleteWalletTransformer(
                    selectedWalletIndex = newSelectedWalletIndex,
                    deletedWalletId = action.deletedWalletId,
                )
            },
        )
    }

    private fun updateStateByDeleteWalletTransformer(selectedWalletIndex: Int, deletedWalletId: UserWalletId) {
        stateHolder.update(
            DeleteWalletTransformer(
                selectedWalletIndex = selectedWalletIndex,
                deletedWalletId = deletedWalletId,
            ),
        )
    }

    private suspend fun unlockWallet(action: WalletsUpdateActionResolver.Action.UnlockWallet) {
        delay(timeMillis = 700)

        stateHolder.update(
            transformer = UnlockWalletTransformer(
                unlockedWallets = action.unlockedWallets,
                clickIntents = clickIntents,
                walletImageResolver = walletImageResolver,
                getWalletIconUseCase = getWalletIconUseCase,
            ),
        )

        walletScreenContentLoader.load(
            userWallet = action.selectedWallet,
            coroutineScope = modelScope,
        )

        action.unlockedWallets.onEach { userWallet ->
            fetchWalletContent(userWallet = userWallet)
        }
    }

    private fun demonstrateWalletsScrollPreview(direction: Direction) {
        modelScope.launch(dispatchers.mainImmediate) {
            delay(timeMillis = 1_800)

            walletEventSender.send(
                event = WalletEvent.DemonstrateWalletsScrollPreview(direction = direction),
            )
        }
    }

    private fun scrollToWallet(prevIndex: Int, newIndex: Int, onConsume: () -> Unit = {}) {
        // Should not show scroll animation if WalletScreen isn't in the background.
        if (screenLifecycleProvider.isBackgroundState.value) {
            onConsume()
            stateHolder.update(
                ScrollToWalletTransformer(
                    prevIndex = prevIndex,
                    newIndex = newIndex,
                    currentStateProvider = Provider(action = stateHolder::value),
                    shouldAnimateScroll = false,
                    stateUpdater = { newState -> stateHolder.update { newState } },
                    onConsume = {},
                ),
            )
        } else {
            stateHolder.update(
                ScrollToWalletTransformer(
                    prevIndex = prevIndex,
                    newIndex = newIndex,
                    currentStateProvider = Provider(action = stateHolder::value),
                    stateUpdater = { newState -> stateHolder.update { newState } },
                    onConsume = onConsume,
                ),
            )
        }
    }

    private fun fetchWalletContent(userWallet: UserWallet, forceUpdate: Boolean = false) {
        /*
         * Updating the balance of the current wallet is an essential part of InitializationWallets,
         * so the coroutine is launched in the current context
         */
        modelScope.launch {
            walletContentFetcher(userWalletId = userWallet.walletId, forceUpdate = forceUpdate)
        }
    }

    private fun subscribeToMainScreenQrScanning() {
        listenToQrScanningUseCase.listen(SourceType.MAIN_SCREEN)
            .getOrElse { emptyFlow() }
            .onEach { rawResult -> handleQrResult(rawResult.qrCode, rawResult.resultSource) }
            .launchIn(modelScope)
    }

    private fun subscribeToTangemPayTransactionDeepLink() {
        walletDeepLinkActionListener.showTangemPayTransactionFlow
            .onEach { data ->
                innerWalletRouter.dialogNavigation.activate(
                    WalletDialogConfig.TangemPayTransactionDetails(
                        isBalanceHidden = stateHolder.value.isHidingMode,
                        transaction = data.transaction,
                        walletId = data.userWalletId,
                        customerId = data.customerId,
                    ),
                )
            }
            .launchIn(modelScope)
    }

    private suspend fun handleQrResult(qrCode: String, resultSource: QrResultSource) {
        val target = resolveQrSendTargetsUseCase(qrCode)
        handleQrTarget(target, resultSource)
    }

    private fun handleQrTarget(target: QrSendTarget, resultSource: QrResultSource) {
        when (target) {
            is QrSendTarget.WalletConnect -> {
                val source = when (resultSource) {
                    QrResultSource.CLIPBOARD -> WcPairRequest.Source.CLIPBOARD
                    QrResultSource.CAMERA,
                    QrResultSource.GALLERY,
                    -> WcPairRequest.Source.QR
                }
                wcPairService.pair(
                    WcPairRequest(
                        userWalletId = stateHolder.getSelectedWalletId(),
                        uri = target.uri,
                        source = source,
                        screen = WcPairRequest.Screen.MAIN,
                    ),
                )
            }
            is QrSendTarget.McpAuthorization -> {
                mcpRequestService.request(McpRequest.Pair(userCode = target.userCode))
            }
            is QrSendTarget.DeepLink -> deeplinkLauncher.launch(target.uri, shouldReportFailure = false)
            is QrSendTarget.Single -> {
                innerWalletRouter.openSend(
                    userWalletId = target.userWalletId,
                    currency = target.currency,
                    address = target.address,
                    amount = target.amount?.parseBigDecimal(target.currency.decimals),
                    tag = target.memo,
                    entryType = SendFeatureEntry.Send.EntryType.QR,
                )
            }
            is QrSendTarget.Multiple -> {
                innerWalletRouter.openNetworkSelectionBottomSheet(target)
            }
            is QrSendTarget.AddressSameAsWallet -> {
                uiMessageSender.send(WalletAlertUM.qrCodeAddressSameAsWallet())
            }
            is QrSendTarget.Warning -> {
                uiMessageSender.send(
                    WalletAlertUM.qrCodeUnsupportedParams(
                        unsupportedParams = target.unsupportedParams,
                        onContinue = { handleQrTarget(target.target, resultSource) },
                    ),
                )
            }
            is QrSendTarget.Error -> handleQrError(target.error)
        }
    }

    private fun handleQrError(error: ClassifiedQrContent.Error) {
        when (error) {
            is ClassifiedQrContent.Error.Unrecognized -> {
                analyticsEventsHandler.send(
                    WalletScreenAnalyticsEvent.MainScreen.NoticeUnrecognizedQr(),
                )
                uiMessageSender.send(WalletAlertUM.qrCodeUnrecognized())
            }
            is ClassifiedQrContent.Error.UnsupportedNetwork -> {
                analyticsEventsHandler.send(
                    WalletScreenAnalyticsEvent.MainScreen.NoticeNoAvailableTokens(
                        blockchain = error.blockchain,
                    ),
                )
                uiMessageSender.send(WalletAlertUM.qrCodeUnsupportedNetwork())
            }
        }
    }

    private fun applyPendingAssetsDiscovery() {
        startAssetsDiscoveryUseCase.applyPendingAssetsDiscovery()
    }

    private fun syncAddressBooks() {
        modelScope.launch {
            syncAddressBooksUseCase()
                .onLeft { TangemLogger.e("Failed to sync address books: $it") }
        }
    }

    /**

     * on the backend (onboarding). See [ApplyPushNotificationFirstActivationUseCase].
     */
    private fun applyPushFirstActivationIfNeeded() {
        modelScope.launch {
            if (!systemNotificationsStateProvider.areNotificationsEnabled()) return@launch
            if (!notificationsRepository.isUserAllowToSubscribeOnPushNotifications()) return@launch
            userWalletsListRepository.userWalletsSync().forEach { wallet ->
                applyPushNotificationFirstActivationUseCase(wallet.walletId)
            }
        }
    }

    inner class AskBiometryModelCallbacks : AskBiometryComponent.ModelCallbacks {
        override fun onAllowed() {
            analyticsEventsHandler.send(
                WalletScreenAnalyticsEvent.MainScreen.EnableBiometrics(AnalyticsParam.OnOffState.On),
            )
            innerWalletRouter.dialogNavigation.dismiss()
        }

        override fun onDenied() {
            analyticsEventsHandler.send(
                WalletScreenAnalyticsEvent.MainScreen.EnableBiometrics(AnalyticsParam.OnOffState.Off),
            )
            innerWalletRouter.dialogNavigation.dismiss()
        }
    }

    inner class TangemPayAccountsBlockCallback : TangemPayAccountsBlockComponent.ModelCallback {
        override fun onGroupExpanded() {
            walletEventSender.send(WalletEvent.CollapseBalance)
        }

        override fun onPaymentAccountOpened(userWalletId: UserWalletId) {
            walletTangemPayAnalyticsEventSender.onAccountOpened(
                userWalletId = userWalletId,
                accountType = AccountType.PAYMENT,
            )
        }

        override fun onMoneyAccountOpened(userWalletId: UserWalletId) {
            walletTangemPayAnalyticsEventSender.onAccountOpened(
                userWalletId = userWalletId,
                accountType = AccountType.MONEY,
            )
        }

        override fun onBottomSheetShown() {
            isSurfaceBusy.value = true
        }
    }

    inner class MoneyAccountActivationCallback : MoneyAccountActivationComponent.ModelCallback {
        override fun onActivationDismiss() {
            innerWalletRouter.dialogNavigation.dismiss()
        }
    }

    inner class TangemPayKycRejectedCallbacks : KycRejectedCallbacks {
        override fun onClickYourProfile(userWalletId: UserWalletId) {
            clickIntents.onKycRejectedOpenProfileClicked(userWalletId)
        }

        override fun onClickGoToSupport(customerId: String) {
            clickIntents.onKycRejectedGoToSupportClicked(customerId)
        }

        override fun onClickHideKyc(userWalletId: UserWalletId) {
            clickIntents.onKycRejectedHideKycClicked(userWalletId)
        }
    }

    inner class AskForPushNotificationsCallbacks : PushNotificationsModelCallbacks {

        override fun onAllowSystemPermission() {
            innerWalletRouter.dialogNavigation.dismiss()
            applyPushFirstActivationIfNeeded()
        }

        override fun onDenySystemPermission() {
            innerWalletRouter.dialogNavigation.dismiss()
            applyPushFirstActivationIfNeeded()
        }

        override fun onDismiss() {
            innerWalletRouter.dialogNavigation.dismiss()
        }
    }

    private companion object {
        const val REFRESH_WALLET_BACKGROUND_TIMER_MILLIS = 10000L
        const val EXPRESS_STATUS_UPDATE_DELAY = 10000L
        const val JOINT_ACCOUNTS_WAIT_MILLIS = 3000L
    }
}

private fun AccountList.listedJointAccountIds(): Set<String> = accounts
    .filterIsInstance<Account.Joint>()
    .mapTo(mutableSetOf()) { it.accountId.value.lowercase() }

/** Joint accounts are reported by their own counters; Payment, Money and the other service accounts by none */
internal fun AccountList.personalAccountsCount(): Int = accounts.count { it is Account.Personal }

/** Archived joint accounts are not in [accountList], so only the statuses of the accounts it holds are counted */
internal fun jointAccountsCounts(
    accountList: AccountList,
    jointAccounts: List<JointAccount>,
): WalletScreenAnalyticsEvent.MainScreen.ScreenOpened.JointAccountsCounts {
    val listedIds = accountList.listedJointAccountIds()
    val statuses = jointAccounts
        .filter { it.cryptoAccountId.lowercase() in listedIds }
        .map(JointAccount::status)

    return WalletScreenAnalyticsEvent.MainScreen.ScreenOpened.JointAccountsCounts(
        active = statuses.count { it == JointAccount.Status.ACTIVE },
        pending = statuses.count { it == JointAccount.Status.PENDING || it == JointAccount.Status.CONFIRMING },
    )
}

/**
 * The wallet [subscribeJointAccountPolling][WalletModel.subscribeJointAccountPolling] should poll for, or `null`
 * if there's nothing to poll — the screen is backgrounded, no wallet is selected, or the selected wallet has no
 * joint account.
 */
internal fun jointPollingTarget(
    isBackground: Boolean,
    selectedWalletId: UserWalletId?,
    accountStatusLists: List<AccountStatusList>,
): UserWalletId? {
    if (isBackground || selectedWalletId == null) return null

    val hasJointAccount = accountStatusLists
        .firstOrNull { it.userWalletId == selectedWalletId }
        ?.accountStatuses
        ?.any { it is AccountStatus.Joint } == true

    return selectedWalletId.takeIf { hasJointAccount }
}