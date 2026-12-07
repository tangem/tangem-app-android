package com.tangem.tap

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import arrow.core.getOrElse
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.di.RootAppComponentContext
import com.tangem.core.navigation.impl.deeplink.DeepLinkHandlerRegistry
import com.tangem.core.ui.extensions.LocalUserInteractionTracker
import com.tangem.core.ui.extensions.UserInteractionTracker
import com.tangem.data.balancehiding.DefaultDeviceFlipDetector
import com.tangem.data.card.sdk.CardSdkOwner
import com.tangem.domain.apptheme.model.AppThemeMode
import com.tangem.domain.card.repository.CardRepository
import com.tangem.domain.marketing.MarketingUidBindingRepository
import com.tangem.domain.settings.SetGooglePayAvailabilityUseCase
import com.tangem.domain.settings.SetGoogleServicesAvailabilityUseCase
import com.tangem.domain.staking.SendUnsubmittedHashesUseCase
import com.tangem.domain.wallets.backup.WalletCardsBackupDeliveryScheduler
import com.tangem.features.earn.product.api.session.EarnTxTracker
import com.tangem.features.hotwallet.HotWalletFeatureToggles
import com.tangem.features.marketing.api.MarketingDeepLinkKeys
import com.tangem.features.tester.api.TesterMenuLauncher
import com.tangem.features.wallet.deeplink.WalletDeepLinkActionTrigger
import com.tangem.google.GoogleServicesHelper
import com.tangem.google.auth.GoogleAuthActivityResultBridge
import com.tangem.spend.pushProvisioning.PushProvisioningActivityBridge
import com.tangem.store.features.adoffer.api.AdOfferKeyReceiver
import com.tangem.tap.common.ActivityResultCallbackHolder
import com.tangem.tap.common.OnActivityResultCallback
import com.tangem.tap.common.analytics.events.Push
import com.tangem.tap.common.apptheme.MutableAppThemeModeHolder
import com.tangem.tap.common.pushes.PayloadToDeeplinkConverter
import com.tangem.tap.features.intentHandler.handlers.BackgroundScanIntentHandler
import com.tangem.tap.features.main.MainViewModel
import com.tangem.tap.routing.component.RoutingComponent
import com.tangem.tap.routing.utils.DeepLinkFactory
import com.tangem.tap.routing.utils.DeeplinkSource
import com.tangem.tap.routing.utils.PromoPageRouter
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import com.tangem.wallet.BuildConfig
import dagger.Lazy
import dagger.hilt.EntryPoints
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@Suppress("LargeClass")
@AndroidEntryPoint
class MainActivity : AppCompatActivity(), ActivityResultCallbackHolder {

    /** Router for opening tester menu */
    @Inject
    lateinit var cardSdkOwner: CardSdkOwner

    @Inject
    lateinit var sendUnsubmittedHashesUseCase: SendUnsubmittedHashesUseCase

    @Inject
    lateinit var earnTxTracker: EarnTxTracker

    @Inject
    lateinit var analyticsEventsHandler: AnalyticsEventHandler

    @Inject
    @RootAppComponentContext
    internal lateinit var rootComponentContext: AppComponentContext

    @Inject
    internal lateinit var routingComponentFactory: RoutingComponent.Factory

    @Inject
    lateinit var cardRepository: CardRepository

    @Inject
    lateinit var setGoogleServicesAvailabilityUseCase: SetGoogleServicesAvailabilityUseCase

    @Inject
    lateinit var setGooglePayAvailabilityUseCase: SetGooglePayAvailabilityUseCase

    @Inject
    internal lateinit var defaultDeviceFlipDetector: DefaultDeviceFlipDetector

    @Inject
    internal lateinit var deeplinkFactory: DeepLinkFactory

    @Inject
    internal lateinit var promoPageRouter: PromoPageRouter

    @Inject
    internal lateinit var adOfferKeyReceiver: AdOfferKeyReceiver

    @Inject
    internal lateinit var deepLinkHandlerRegistry: DeepLinkHandlerRegistry

    @Inject
    internal lateinit var marketingUidBindingRepository: MarketingUidBindingRepository

    @Inject
    internal lateinit var appCoroutineScope: AppCoroutineScope

    @Inject
    internal lateinit var testerMenuLauncher: TesterMenuLauncher

    @Inject
    internal lateinit var backgroundScanIntentHandler: BackgroundScanIntentHandler

    @Inject
    internal lateinit var googleAuthActivityResultBridge: Lazy<GoogleAuthActivityResultBridge>

    @Inject
    internal lateinit var pushProvisioningActivityBridge: PushProvisioningActivityBridge

    @Inject
    internal lateinit var hotWalletFeatureToggles: HotWalletFeatureToggles

    @Inject
    internal lateinit var walletCardsBackupDeliveryScheduler: WalletCardsBackupDeliveryScheduler

    @Inject
    internal lateinit var lockUserWalletsTimer: LockUserWalletsTimer

    @Inject
    internal lateinit var walletDeepLinkActionTrigger: WalletDeepLinkActionTrigger

    private lateinit var appThemeModeFlow: SharedFlow<AppThemeMode>

    private val onActivityResultCallbacks = mutableListOf<OnActivityResultCallback>()

    override fun onCreate(savedInstanceState: Bundle?) {
        TangemLogger.i("onCreate: data=${intent?.data}, extras=${intent?.extras?.keySet()}")
        // fields are injected in super.onCreate, and the SDKs must see this activity being created
        EntryPoints.get(applicationContext, ApplicationEntryPoint::class.java)
            .getAnalyticsHandlersInitializer()
            .awaitInitialized()
        // We need to call it before onCreate to prevent unnecessary activity recreation
        installAppTheme()

        val splashScreen = installSplashScreen()
        TangemLogger.i("Splash screen installed")

        applyEdgeToEdge()

        super.onCreate(savedInstanceState)

        // Before the root content, so a launch by a link or a push skips the promo check rather than interrupts it.
        // A restored or Recents launch gets the original intent again, which is not a new opening
        val isFreshLaunch = savedInstanceState == null &&
            intent?.flags?.and(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
        if (isFreshLaunch && intent != null) {
            notifyIfOpenedByLinkOrPush(intent)
            handleMarketingParams(intent)
        }

        // We have to allow adjust_resize (can only be specified in the manifest) for Android <=10,
        // in order for imePadding to work correctly
        // for Android 11+ we set SOFT_INPUT_ADJUST_NOTHING to prevent resizing the layout
        // so that we don't have any distortions in the layout when displaying the keyboard
        // https://issuetracker.google.com/issues/266331465
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            window.setHideOverlayWindows(true)
        }

        // Its init starts loading the resources the app needs
        ViewModelProvider(this)[MainViewModel::class.java]

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The androidx wrapper resets the system bars to the theme before calling its listener
            getSplashScreen().setOnExitAnimationListener { it.remove() }
        } else {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }

        installActivityDependencies()
        observeAppThemeModeUpdates()

        val routingComponent = createRoutingComponent()
        splashScreen.setKeepOnScreenCondition { !routingComponent.isInitialized.value }
        lifecycleScope.launch {
            routingComponent.isInitialized.first { it }
            TangemLogger.withTag("MainActivity").i("Splash screen dismissed")
        }
        setRootContent(routingComponent)

        initContent()

        sendStakingUnsubmittedHashes()
        earnTxTracker.resume()
        sendPendingWalletCardsBackups()
        checkGoogleServicesAvailability()

        lifecycle.addObserver(WindowObscurationObserver)
        lifecycle.addObserver(defaultDeviceFlipDetector)

        if (BuildConfig.TESTER_MENU_ENABLED) {
            lifecycle.addObserver(testerMenuLauncher.launchOnKeyEventObserver)
            testerMenuLauncher.registerTesterMenuShortcut()
        }

        if (intent != null) {
            handleDeepLink(intent = intent, isFromOnNewIntent = false)
        }
    }

    private fun applyEdgeToEdge() {
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                Color.Transparent.toArgb(),
                Color.Transparent.toArgb(),
            ),
        )
    }

    private fun createRoutingComponent(): RoutingComponent = routingComponentFactory.create(
        context = rootComponentContext,
        launchMode = backgroundScanIntentHandler.getInitScreenLaunchMode(intent),
    )

    private fun setRootContent(routingComponent: RoutingComponent) {
        val userInteractionTracker = object : UserInteractionTracker {
            override fun onUserInteraction() {
                lockUserWalletsTimer.restart()
            }
        }

        setContent {
            CompositionLocalProvider(LocalUserInteractionTracker provides userInteractionTracker) {
                routingComponent.Content(
                    Modifier
                        .fillMaxSize()
                        .semantics { testTagsAsResourceId = true },
                )
            }
        }
    }

    private fun installActivityDependencies() {
        cardSdkOwner.register(activity = this)

        lockUserWalletsTimer.attach(owner = this)

        pushProvisioningActivityBridge.attach(activity = this)

        if (hotWalletFeatureToggles.isGoogleDriveBackupEnabled) {
            googleAuthActivityResultBridge.get().attach(registry = activityResultRegistry, lifecycle = lifecycle)
        }
    }

    private fun installAppTheme() {
        appThemeModeFlow = createAppThemeModeFlow()
        val mode = runBlocking {
            withTimeoutOrNull(APP_THEME_LOAD_TIMEOUT.seconds) {
                appThemeModeFlow.first()
            } ?: AppThemeMode.DEFAULT
        }

        updateAppTheme(mode)
    }

    private fun observeAppThemeModeUpdates() {
        appThemeModeFlow
            .flowWithLifecycle(lifecycle)
            .onEach(::updateAppTheme)
            .launchIn(lifecycleScope)
    }

    @SuppressLint("SourceLockedOrientationActivity")
    private fun initContent() {
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            NavBarInsetsFragmentLifecycleCallback(),
            true,
        )

        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.O) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    private fun createAppThemeModeFlow(): SharedFlow<AppThemeMode> {
        val tangemApplication = requireNotNull(application as? TangemApplication) {
            "Application is null"
        }

        return tangemApplication.getAppThemeModeUseCase()
            .filterNotNull()
            .distinctUntilChanged()
            .map { maybeMode ->
                maybeMode.getOrElse { AppThemeMode.DEFAULT }
            }
            .shareIn(
                scope = lifecycleScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            )
    }

    override fun onStart() {
        super.onStart()
        TangemLogger.i("onStart")
    }

    override fun onStop() {
        super.onStop()
        TangemLogger.i("onStop")
    }

    override fun onDestroy() {
        TangemLogger.i("onDestroy")
        if (hotWalletFeatureToggles.isGoogleDriveBackupEnabled) {
            googleAuthActivityResultBridge.get().detach(registry = activityResultRegistry)
        }
        pushProvisioningActivityBridge.detach(activity = this)
        // workaround: kill process when activity destroy to avoid state when lock() wallets
        // and navigation to unlock screen was skipped because system kills activity but not process
        if (BuildConfig.BUILD_TYPE != MOCKED_BUILD_TYPE) {
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        super.onDestroy()
    }

    private fun updateAppTheme(appThemeMode: AppThemeMode) {
        val mode = when (appThemeMode) {
            AppThemeMode.FORCE_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            AppThemeMode.FORCE_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            AppThemeMode.FOLLOW_SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }

        setDefaultNightMode(mode)

        MutableAppThemeModeHolder.value = appThemeMode
        MutableAppThemeModeHolder.isDarkThemeActive = isDarkTheme()
    }

    private fun isDarkTheme(): Boolean {
        return when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            Configuration.UI_MODE_NIGHT_NO -> false
            Configuration.UI_MODE_NIGHT_UNDEFINED -> false
            else -> false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        TangemLogger.i("onNewIntent: data=${intent.data}, extras=${intent.extras?.keySet()}")

        val isFromPush = intent.extras?.containsKey(OPENED_FROM_GCM_PUSH) == true
        val pushPayload = PayloadToDeeplinkConverter.bundleToPayload(intent.extras)
        if (isFromPush && !PayloadToDeeplinkConverter.isOpenReportedByTangemPayHandler(pushPayload)) {
            analyticsEventsHandler.send(Push.PushNotificationOpened())
        }

        notifyIfOpenedByLinkOrPush(intent)
        handleMarketingParams(intent)
        handleDeepLink(intent = intent, isFromOnNewIntent = true)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        pushProvisioningActivityBridge.onActivityResult(requestCode = requestCode, resultCode = resultCode, data = data)
        onActivityResultCallbacks.toList().forEach { it(requestCode, resultCode, data) }
    }

    override fun addOnActivityResultCallback(callback: OnActivityResultCallback) {
        onActivityResultCallbacks.remove(callback)
        onActivityResultCallbacks.add(callback)
    }

    override fun removeOnActivityResultCallback(callback: OnActivityResultCallback) {
        onActivityResultCallbacks.remove(callback)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()

        lockUserWalletsTimer.restart()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val isHandled = WindowObscurationObserver.dispatchTouchEvent(event, analyticsEventsHandler)
        return if (isHandled) super.dispatchTouchEvent(event) else false
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return if (BuildConfig.TESTER_MENU_ENABLED) {
            testerMenuLauncher.launchOnKeyEventObserver.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
        } else {
            super.dispatchKeyEvent(event)
        }
    }

    private fun notifyIfOpenedByLinkOrPush(intent: Intent) {
        // A card tap starts the app with the card's NDEF link as its data, which is not a deep link
        val isDeepLink = intent.data != null && intent.action != NfcAdapter.ACTION_NDEF_DISCOVERED
        val isFromPush = intent.extras?.containsKey(OPENED_FROM_GCM_PUSH) == true
        if (isDeepLink || isFromPush || PayloadToDeeplinkConverter.convertBundle(intent.extras) != null) {
            walletDeepLinkActionTrigger.onOpenedByLinkOrPush()
        }
    }

    private fun handleMarketingParams(intent: Intent) {
        val deepLink = intent.data ?: PayloadToDeeplinkConverter.convertBundle(intent.extras)?.toUri() ?: return
        bindMarketingUid(deepLink)
        promoPageRouter.savePage(deepLink)
        adOfferKeyReceiver.receiveMarketingLink(deepLink)
    }

    private fun bindMarketingUid(deepLink: Uri) {
        // `wc:` and other opaque links have no query: getQueryParameters throws for them
        if (deepLink.isOpaque) return

        val uid = deepLink.getQueryParameters(MarketingDeepLinkKeys.UID_KEY).firstOrNull(String::isNotEmpty) ?: return
        if (deepLinkHandlerRegistry.find(deepLink) == null) return

        appCoroutineScope.launch { marketingUidBindingRepository.bind(uid) }
    }

    private fun handleDeepLink(intent: Intent, isFromOnNewIntent: Boolean) {
        val externalDeepLink = intent.data
        // Covers every payload shape, including the `link` key: see PayloadToDeeplinkConverter.
        val extrasDeepLink = PayloadToDeeplinkConverter.convertBundle(intent.extras)?.toUri()

        when {
            // External deep links (browser / universal links) arrive via intent.data — never gated.
            externalDeepLink != null ->
                launchDeepLink(externalDeepLink, isFromOnNewIntent, DeeplinkSource.External)
            // A deep link reconstructed from a notification payload: the push policy is applied by the handlers.
            extrasDeepLink != null -> launchDeepLink(extrasDeepLink, isFromOnNewIntent, DeeplinkSource.Push)
        }
    }

    private fun launchDeepLink(deeplinkUri: Uri, isFromOnNewIntent: Boolean, source: DeeplinkSource) {
        deeplinkFactory.handleDeeplink(
            deeplinkUri = deeplinkUri,
            coroutineScope = lifecycleScope,
            isFromOnNewIntent = isFromOnNewIntent,
            source = source,
        )
    }

    private fun sendStakingUnsubmittedHashes() {
        lifecycleScope.launch {
            sendUnsubmittedHashesUseCase.invoke()
                .onLeft { TangemLogger.e(it.toString()) }
                .onRight { TangemLogger.d("Submitting hashes succeeded") }
        }
    }

    private fun sendPendingWalletCardsBackups() {
        walletCardsBackupDeliveryScheduler.schedule()
    }

    private fun checkGoogleServicesAvailability() {
        val isGoogleServicesAvailable = GoogleServicesHelper.checkGoogleServicesAvailability(this)

        lifecycleScope.launch {
            setGoogleServicesAvailabilityUseCase(isGoogleServicesAvailable)

            if (isGoogleServicesAvailable) {
                val paymentsClient = GoogleServicesHelper.createPaymentsClient(this@MainActivity)
                val isGooglePayAvailable = GoogleServicesHelper.checkGooglePayAvailability(paymentsClient)
                setGooglePayAvailabilityUseCase(isGooglePayAvailable)
            } else {
                setGooglePayAvailabilityUseCase(false)
            }
        }
    }

    companion object {
        private const val APP_THEME_LOAD_TIMEOUT = 2
        private const val MOCKED_BUILD_TYPE = "mocked"
        private const val OPENED_FROM_GCM_PUSH = "google.sent_time" // every bundle from FCM contains this key
    }
}