package com.tangem.tap.routing.component.impl

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.subscribe
import com.arkivanov.essenty.lifecycle.subscribe
import com.tangem.core.res.R
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.api.AnalyticsExceptionHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.models.ExceptionAnalyticsEvent
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.navigation.impl.router.RootNavigation
import com.tangem.core.ui.UiDependencies
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.hotWalletsCount
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.wallets.usecase.GetCompletedBackupsUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.domain.models.wallet.isImported
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.onboarding.repository.OnboardingRepository
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.callprotection.CallProtectionComponent
import com.tangem.features.commonfeatures.api.portfolioselector.GlobalPortfolioSelectorComponent
import com.tangem.features.disclaimer.api.components.DisclaimerFeatureEntry
import com.tangem.features.hotwallet.HotAccessCodeRequestComponent
import com.tangem.features.hotwallet.accesscoderequest.proxy.HotWalletPasswordRequesterProxy
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.features.wallet.WalletLinkComponent
import com.tangem.features.onboarding.v2.common.analytics.OnboardingEvent
import com.tangem.features.promobanners.api.swapcashback.CampaignsComponent
import com.tangem.features.walletconnect.components.WcRoutingComponent
import com.tangem.features.welcome.WelcomeFeatureEntry
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.hot.sdk.android.create
import com.tangem.sdk.api.BackupServiceProvider
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.tap.LockUserWalletsTimer
import com.tangem.tap.common.analytics.appsflyer.AppsFlyerDeeplinkRouter
import com.tangem.tap.features.hot.TangemHotSDKProxy
import com.tangem.tap.features.scanfails.ScanFailsComponent
import com.tangem.tap.features.scanfails.ScanFailsRequesterProxy
import com.tangem.tap.routing.InitialRoute
import com.tangem.tap.routing.RootContent
import com.tangem.tap.routing.component.RoutingComponent
import com.tangem.tap.routing.startup.AppStartupGateComponent
import com.tangem.tap.routing.utils.ChildFactory
import com.tangem.tap.routing.utils.CardSdkSupportChatRouter
import com.tangem.tap.routing.utils.PromoPageRouter
import com.tangem.tap.routing.utils.recoverStack
import com.tangem.tap.routing.utils.RootDeepLinkDispatcher
import com.tangem.utils.logging.TangemLogger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Suppress("LongParameterList", "LargeClass")
internal class DefaultRoutingComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted val launchMode: InitScreenLaunchMode,
    private val childFactory: ChildFactory,
    rootNavigation: RootNavigation,
    private val uiDependencies: UiDependencies,
    private val wcRoutingComponentFactory: WcRoutingComponent.Factory,
    private val campaignsComponentFactory: CampaignsComponent.Factory,
    private val rootDeepLinkDispatcher: RootDeepLinkDispatcher,
    private val tangemHotSDKProxy: TangemHotSDKProxy,
    private val hotAccessCodeRequestComponentFactory: HotAccessCodeRequestComponent.Factory,
    private val hotAccessCodeRequesterProxy: HotWalletPasswordRequesterProxy,
    private val appStartupGateComponentFactory: AppStartupGateComponent.Factory,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val cardRepository: CardRepository,
    private val onboardingRepository: OnboardingRepository,
    private val appsFlyerDeeplinkRouter: AppsFlyerDeeplinkRouter,
    private val promoPageRouter: PromoPageRouter,
    private val cardSdkSupportChatRouter: CardSdkSupportChatRouter,
    private val lockUserWalletsTimer: LockUserWalletsTimer,
    private val trackingContextProxy: TrackingContextProxy,
    private val scanFailsComponentFactory: ScanFailsComponent.Factory,
    private val scanFailsRequesterProxy: ScanFailsRequesterProxy,
    private val walletLinkComponentFactory: WalletLinkComponent.Factory,
    private val globalPortfolioSelectorComponentFactory: GlobalPortfolioSelectorComponent.Factory,
    private val callProtectionComponentFactory: CallProtectionComponent.Factory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    private val analyticsExceptionHandler: AnalyticsExceptionHandler,
    private val backupServiceProvider: BackupServiceProvider,
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase,
    private val getCompletedBackupsUseCase: GetCompletedBackupsUseCase,
    private val allServicesFeatureToggles: AllServicesFeatureToggles,
    private val adOfferService: AdOfferService,
) : RoutingComponent,
    AppComponentContext by context {

    private val wcRoutingComponent: WcRoutingComponent by lazy {
        wcRoutingComponentFactory
            .create(child("wcRoutingComponent"), params = Unit)
    }

    private val campaignsComponent: CampaignsComponent by lazy {
        campaignsComponentFactory
            .create(child("swapCashbackCampaign"), params = Unit)
    }

    private val hotAccessCodeRequestComponent: HotAccessCodeRequestComponent by lazy {
        hotAccessCodeRequestComponentFactory
            .create(child("hotAccessCodeRequestComponent"), Unit)
    }

    override val isInitialized: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val appStartupGateComponent: AppStartupGateComponent by lazy {
        appStartupGateComponentFactory.create(
            context = child("appStartupGate"),
            onGateShown = { isInitialized.value = true },
        )
    }

    private val scanFailsComponent: ScanFailsComponent by lazy {
        scanFailsComponentFactory
            .create(child("scanFailsComponent"), Unit)
    }

    /** Created eagerly: it serves link requests from any feature, including before the first frame is drawn */
    private val walletLinkComponent: WalletLinkComponent =
        walletLinkComponentFactory.create(child("walletLinkComponent"), Unit)

    /** Created eagerly: it serves pick requests from deeplinks, which can arrive before the first frame is drawn */
    private val globalPortfolioSelectorComponent: GlobalPortfolioSelectorComponent =
        globalPortfolioSelectorComponentFactory.create(child("globalPortfolioSelectorComponent"), Unit)

    private val callProtectionComponent: CallProtectionComponent =
        callProtectionComponentFactory.create(child("callProtectionComponent"), Unit)

    private val navigation = rootNavigation.stackNavigation

    private val stack: Value<ChildStack<FeatureEntry, ComposableContentComponent>> = childStack(
        source = navigation,
        initialStack = { listOf(InitialRoute) },
        serializer = null, // never restored: a restored stack would skip unlocking the wallets
        handleBackButton = true,
        childFactory = { route, childContext ->
            try {
                childFactory.createChild(route, childByContext(childContext))
            } catch (e: Exception) {
                TangemLogger.e("App Router Failed", e)
                analyticsExceptionHandler.sendException(
                    ExceptionAnalyticsEvent(exception = e, params = mapOf("Category" to "App Routing")),
                )
                EmptyChild
            }
        },
    )

    private val currentRoute = MutableStateFlow<FeatureEntry?>(null)

    private var lastShownStack: List<FeatureEntry> = listOf(InitialRoute)

    init {
        stack.subscribe(lifecycle) { stack ->
            val routes = stack.items.map { it.configuration }
            val failedRoutes = stack.items.filter { it.instance === EmptyChild }.map { it.configuration }.toSet()
            if (failedRoutes.isNotEmpty()) {
                recoverStack(routes, failedRoutes, lastShownStack)
                    ?.let { recoveredStack -> router.navigate(transformer = { recoveredStack }) }
                return@subscribe
            }

            lastShownStack = routes
            currentRoute.value = stack.active.configuration
            wcRoutingComponent.onRootScreenChange(isWalletConnectRequestAllowed(stack.active.configuration))
        }

        configureProxies()
        componentScope.launch { resolveAndNavigate() }
        rootDeepLinkDispatcher.observe(scope = componentScope, currentRoute = currentRoute, router = router)
        appsFlyerDeeplinkRouter.observe(scope = componentScope, currentRoute = currentRoute, router = router)
        promoPageRouter.observe(scope = componentScope, currentRoute = currentRoute, router = router)
        lockUserWalletsTimer.observe(scope = componentScope, router = router)
        cardSdkSupportChatRouter.observe(scope = componentScope, router = router)
    }

    /** Startup screens come before the user is in a wallet, where a WalletConnect request has nothing to act on. */
    private fun isWalletConnectRequestAllowed(route: FeatureEntry): Boolean = when (route) {
        InitialRoute,
        is WelcomeFeatureEntry,
        is DisclaimerFeatureEntry,
        is StoriesFeatureEntry,
        -> false
        else -> true
    }

    private suspend fun resolveAndNavigate() {
        adOfferService.start()
        appStartupGateComponent.await()
        navigateToStartRoute()
    }

    private suspend fun navigateToStartRoute() {
        val initialRoute = resolveStartRoute()
        // Behind the splash: the main screen reads the All Services A/B variant synchronously on its first build
        allServicesFeatureToggles.fetchAllServicesVariant()
        onInitialRouteResolved(initialRoute)
        router.replaceAll(initialRoute)
    }

    private suspend fun resolveStartRoute(): FeatureEntry {
        val userWallets = userWalletsListRepository.userWalletsSync()

        return when {
            userWallets.isEmpty() -> navigateForEmptyWallets()
            userWallets.any { it.isLocked } -> WelcomeFeatureEntry
            else -> WalletFeatureEntry
        }
    }

    private suspend fun onInitialRouteResolved(route: FeatureEntry) {
        isInitialized.value = true
        if (route is WalletFeatureEntry) trackSignInEvent()
        checkForUnfinishedBackup()
    }

    // AppsFlyer deep links (referral, tpay_mobileonboard) are routed reactively by AppsFlyerDeeplinkRouter
    // once we settle on a screen a deep link may leave — not resolved here.
    private suspend fun navigateForEmptyWallets(): FeatureEntry {
        // A shown startup gate has already taken the splash down, so waiting would leave a blank screen
        if (launchMode == InitScreenLaunchMode.Standard && !isInitialized.value) adOfferService.awaitStartOffer()
        return IntroductionFeatureEntry(launchMode = launchMode)
    }

    @Composable
    override fun Content(modifier: Modifier) {
        RootContent(
            stack = stack,
            backHandler = backHandler,
            uiDependencies = uiDependencies,
            onBack = router::pop,
            modifier = modifier,
            wcContent = { wcRoutingComponent.Content(it) },
            promoContent = { campaignsComponent.Content(it) },
            walletLinkContent = { walletLinkComponent.Content(it) },
            globalPortfolioSelectorContent = { globalPortfolioSelectorComponent.Content(it) },
            hotAccessCodeContent = { hotAccessCodeRequestComponent.Content(it) },
            startupGateContent = { appStartupGateComponent.Content(it) },
            scanFailsContent = { scanFailsComponent.Content(it) },
            callProtectionContent = { frameModifier, content ->
                callProtectionComponent.Content(modifier = frameModifier, content = content)
            },
        )
    }

    private fun configureProxies() {
        lifecycle.subscribe(
            onCreate = {
                tangemHotSDKProxy.sdkState.value = TangemHotSdk.create(activity)
                hotAccessCodeRequesterProxy.componentRequester.value = hotAccessCodeRequestComponent
                scanFailsRequesterProxy.componentRequester.value = scanFailsComponent
            },
            onDestroy = {
                tangemHotSDKProxy.sdkState.value = null
                hotAccessCodeRequesterProxy.componentRequester.value = null
                scanFailsRequesterProxy.componentRequester.value = null
            },
        )
    }

    /** Stands in for a screen whose component failed to be created, and is dropped from the stack right away. */
    private object EmptyChild : ComposableContentComponent by ComposableContentComponent.EMPTY

    @AssistedFactory
    interface Factory : RoutingComponent.Factory {
        override fun create(context: AppComponentContext, launchMode: InitScreenLaunchMode): DefaultRoutingComponent
    }

    private fun checkForUnfinishedBackup() {
        componentScope.launch(dispatchers.main) {
            val scanResponse = onboardingRepository.getUnfinishedFinalizeOnboarding() ?: return@launch
            messageSender.send(unfinishedBackupFoundDialog(scanResponse))
        }
    }

    private fun unfinishedBackupFoundDialog(scanResponse: ScanResponse): DialogMessage = DialogMessage(
        title = resourceReference(R.string.common_warning),
        message = resourceReference(R.string.welcome_interrupted_backup_alert_message),
        isDismissable = false,
        firstActionBuilder = {
            EventMessageAction(
                title = resourceReference(R.string.welcome_interrupted_backup_alert_resume),
                onClick = {
                    analyticsEventHandler.send(OnboardingEvent.Backup.ResumeInterruptedBackup())
                    resumeUnfinishedBackup(scanResponse)
                },
            )
        },
        secondActionBuilder = {
            EventMessageAction(
                title = resourceReference(R.string.welcome_interrupted_backup_alert_discard),
                onClick = {
                    analyticsEventHandler.send(OnboardingEvent.Backup.CancelInterruptedBackup())
                    messageSender.send(confirmDiscardingBackupDialog(scanResponse))
                },
            )
        },
    )

    private fun confirmDiscardingBackupDialog(scanResponse: ScanResponse): DialogMessage = DialogMessage(
        title = resourceReference(R.string.welcome_interrupted_backup_discard_title),
        message = resourceReference(R.string.welcome_interrupted_backup_discard_message),
        isDismissable = false,
        firstActionBuilder = {
            EventMessageAction(
                title = resourceReference(R.string.welcome_interrupted_backup_discard_resume),
                onClick = { resumeUnfinishedBackup(scanResponse) },
            )
        },
        secondActionBuilder = {
            EventMessageAction(
                title = resourceReference(R.string.welcome_interrupted_backup_discard_discard),
                onClick = { discardSavedBackup() },
            )
        },
    )

    private fun resumeUnfinishedBackup(scanResponse: ScanResponse) {
        router.replaceAll(
            OnboardingFeatureEntry(
                scanResponse = scanResponse,
                mode = OnboardingFeatureEntry.Mode.ContinueFinalize,
            ),
        )
    }

    private fun discardSavedBackup() {
        componentScope.launch(dispatchers.main) {
            backupServiceProvider.backupService.discardSavedBackup()
            val unfinishedBackup = onboardingRepository.getUnfinishedFinalizeOnboarding() ?: return@launch
            cardRepository.finishCardActivation(cardId = unfinishedBackup.card.cardId, hasBackupError = true)
            onboardingRepository.clearUnfinishedFinalizeOnboarding()
            analyticsEventHandler.send(onboardingAnalyticsEvents.onboardingFinished())
        }
    }

    private suspend fun trackSignInEvent() {
        val userWallets = userWalletsListRepository.userWalletsSync()
        val selectedWallet = userWalletsListRepository.selectedUserWalletSync() ?: return
        trackingContextProxy.addContext(selectedWallet)
        analyticsEventHandler.send(
            event = Basic.SignedIn(
                signInType = AnalyticsParam.SignInType.NoSecurity,
                walletsCount = userWallets.size,
                mobileWalletsCount = userWallets.hotWalletsCount(),
                isImported = selectedWallet.isImported(),
                isBackedUp = isWalletBackedUpUseCase(selectedWallet),
                completedBackups = getCompletedBackupsUseCase(selectedWallet),
            ),
        )
    }
}