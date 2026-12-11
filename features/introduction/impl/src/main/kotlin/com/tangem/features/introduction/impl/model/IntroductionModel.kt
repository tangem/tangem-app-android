package com.tangem.features.introduction.impl.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.tangem.features.introduction.InitScreenLaunchMode
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.dialog.Dialogs.hotWalletCreationNotSupportedDialog
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_20
import com.tangem.core.ui.res.generated.icons.ic_wallet_plus_20
import com.tangem.domain.card.analytics.IntroductionProcess
import com.tangem.domain.cloudbackup.usecase.ResolveCloudRestoreBackupsUseCase
import com.tangem.domain.hotwallet.IsHotWalletCreationSupported
import com.tangem.domain.sociallogin.models.SocialLoginProvider
import com.tangem.domain.wallets.usecase.TangemShopOpener
import com.tangem.features.hotwallet.HotWalletFeatureToggles
import com.tangem.features.introduction.IntroductionComponent
import com.tangem.features.introduction.impl.R
import com.tangem.features.introduction.impl.analytics.SocialLoginAnalyticsEvents
import com.tangem.features.introduction.impl.ui.state.CreateWalletUM
import com.tangem.features.introduction.impl.ui.state.WalletOptionUM
import com.tangem.features.introduction.impl.ui.state.IntroductionUM
import com.tangem.features.introduction.impl.ui.state.SocialLoginConsentUM
import com.tangem.features.introduction.impl.ui.state.SocialLoginProgressUM
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.storiesv2.StoriesV2PendingAction
import com.tangem.features.storiesv2.StoriesV2Result
import com.tangem.store.features.adoffer.api.AdOfferService
import com.tangem.store.features.adoffer.api.AdOfferUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import com.tangem.core.res.R as CoreResR
import kotlinx.coroutines.withContext

// TODO [REDACTED_TASK_KEY]: over the LargeClass limit; extract a CreateWalletSheetController like HaveWalletSheetController.
@Suppress("LongParameterList", "LargeClass")
@ModelScoped
internal class IntroductionModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    videoFactory: LoopingVideoController.Factory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    private val entryReasonTracker: IntroductionEntryReasonTracker,
    private val router: Router,
    private val isHotWalletCreationSupported: IsHotWalletCreationSupported,
    private val socialLoginHandler: IntroductionSocialLoginHandler,
    private val hotWalletFeatureToggles: HotWalletFeatureToggles,
    private val resolveCloudRestoreBackups: ResolveCloudRestoreBackupsUseCase,
    private val trackingContextProxy: TrackingContextProxy,
    private val cardScanner: IntroductionCardScanner,
    private val mobileWalletCreator: IntroductionMobileWalletCreator,
    private val referral: IntroductionReferral,
    private val legalLinks: IntroductionLegalLinks,
    private val tangemShopOpener: TangemShopOpener,
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    adOfferService: AdOfferService,
) : Model(), HaveWalletSheetController.Host, IntroductionStories.Host {

    private val params = paramsContainer.require<IntroductionComponent.Params>()

    private var isScreenResumed = false
    private var isVideoRestartPendingResume = false
    private var isCreatingMobileWallet = false
    private var isScanningCard = false
    private var isSigningInSocially = false

    /** Not cancellable: an NFC launch can open the wallet before the reason resolves, and the opening still counts. */
    private val screenOpenedReport: Job = modelScope.launch {
        withContext(NonCancellable) { entryReasonTracker.reportOpening(params.entryReason) }
    }

    private val adOffer = IntroductionAdOffer(
        params = params,
        adOfferService = adOfferService,
        analyticsEventHandler = analyticsEventHandler,
        awaitScreenOpenedReport = { screenOpenedReport.join() },
    )

    /** Fires whenever something may have stopped covering the screen; the offer re-checks [isScreenFree] on each. */
    private val screenCoverChanges = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val video = videoFactory.create(
        scope = modelScope,
        videoRes = R.raw.introduction_background,
        frameSize = BACKGROUND_VIDEO_SIZE,
        diagnosticsSubject = "Welcome video",
        onFailed = { _, hasRenderedFrame -> reportVideoFailed(hasRenderedFrame) },
    )

    val videoState: StateFlow<LoopingVideoState>
        get() = video.state

    private val haveWalletSheet = HaveWalletSheetController(
        host = this,
        scope = modelScope,
        router = router,
        analyticsEventHandler = analyticsEventHandler,
        onboardingAnalyticsEvents = onboardingAnalyticsEvents,
        hotWalletFeatureToggles = hotWalletFeatureToggles,
        resolveCloudRestoreBackups = resolveCloudRestoreBackups,
        socialLoginProvider = socialLoginHandler::provider,
        isSigningInSocially = { isSigningInSocially },
        onSocialLoginClick = { provider -> onSocialLoginClick(provider, AnalyticsParam.ScreensSources.ImportWallet) },
    )

    private val stories = IntroductionStories(
        host = this,
        scope = modelScope,
        analyticsEventHandler = analyticsEventHandler,
        tangemShopOpener = tangemShopOpener,
    )

    private val store = IntroductionStore(
        scope = modelScope,
        analyticsEventHandler = analyticsEventHandler,
        tangemShopOpener = tangemShopOpener,
    )

    val storiesNavigation: SlotNavigation<Unit> get() = stories.navigation

    private val createWalletSheetCollapsed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val uiState: StateFlow<IntroductionUM>
        field = MutableStateFlow(
            IntroductionUM(
                scenes = welcomeScenes,
                adOffer = adOffer.offer.value,
                bottomSheetConfig = null,
                haveWalletBottomSheetConfig = null,
                socialLoginProgress = null,
                socialLoginConsent = null,
                onCreateWalletClick = ::onCreateWalletClick,
                onIHaveWalletClick = ::onIHaveWalletClick,
                onBuyTangemClick = ::onBuyTangemClick,
                onCreateWalletSheetCollapsed = ::onCreateWalletSheetCollapsed,
                onTermsOfServiceClick = legalLinks::openTermsOfService,
                onPrivacyPolicyClick = legalLinks::openPrivacyPolicy,
            ),
        )

    override val haveWalletSheetConfig: TangemBottomSheetConfig? get() = uiState.value.haveWalletBottomSheetConfig

    init {
        // A sheet opened before availability resolves captured no social row, so refresh brings it in.
        modelScope.launch {
            socialLoginHandler.resolveProvider()
            refreshOpenSheets()
        }

        if (params.launchMode == InitScreenLaunchMode.WithCardScan) {
            launchCardScan(onNavigatedAway = ::onTerminalFlowEntered, onFailed = {})
        }

        modelScope.launch { adOffer.offer.drop(1).collect(::onAdOfferChanged) }
        // Not immediate: a tap that closes one thing and opens the next settles before the screen counts as free
        modelScope.launch(dispatchers.main) {
            adOffer.showWhenScreenFree(screenChanges = screenCoverChanges, isScreenFree = ::isScreenFree)
        }
    }

    override fun onDestroy() {
        video.release()
        super.onDestroy()
    }

    private fun reportVideoFailed(hasRenderedFrame: Boolean) {
        if (adOffer.offer.value != null) return
        val stage = if (hasRenderedFrame) {
            IntroductionProcess.WelcomeMediaError.Stage.Playback
        } else {
            IntroductionProcess.WelcomeMediaError.Stage.Load
        }
        analyticsEventHandler.send(IntroductionProcess.WelcomeMediaError(stage))
    }

    fun videoPositionMs(): Long = video.positionMs

    fun setVideoRunning(isRunning: Boolean) {
        isScreenResumed = isRunning
        if (isRunning) {
            stories.onScreenResumed()
            store.onScreenResumed()
        }
        if (isRunning && isVideoRestartPendingResume) {
            isVideoRestartPendingResume = false
            video.restart()
        }
        applyVideoRunning()
        onScreenCoverChanged()
    }

    override fun onStoryVisibilityChanged() {
        applyVideoRunning()
        onScreenCoverChanged()
    }

    /**
     * A slot child leaves its host resumed, so returning from background while the story plays would otherwise
     * restart the video behind it.
     */
    private fun applyVideoRunning() {
        video.setRunning(isRunning = isScreenResumed && !stories.isShown && adOffer.offer.value == null)
    }

    /** A swapped offer stays for the rest of the screen: the video stops under the fade and lets its player go. */
    private fun onAdOfferChanged(offer: AdOfferUM?) {
        if (offer != null) {
            video.setRunning(isRunning = false)
            video.release()
        }
        uiState.update { it.copy(adOffer = offer) }
        applyVideoRunning()
    }

    private fun isScreenFree(): Boolean =
        isScreenResumed && !isAnySheetShown() && !isStoryOnScreen() && !isWalletFlowRunning()

    private fun onScreenCoverChanged() {
        screenCoverChanges.tryEmit(Unit)
    }

    private fun onCreateWalletClick() {
        if (isAnySheetShown() || stories.isOpening || isSigningInSocially) return
        analyticsEventHandler.send(IntroductionProcess.ButtonCreateNewWallet())
        modelScope.launch {
            val referralId = referral.readId()
            analyticsEventHandler.send(
                IntroductionProcess.CreateWalletIntroScreenOpened(screenType = null, referralId = referralId),
            )
        }
        uiState.update { it.copy(bottomSheetConfig = createWalletBottomSheetConfig()) }
    }

    private fun createWalletBottomSheetConfig() = TangemBottomSheetConfig(
        isShown = true,
        onDismissRequest = ::onCreateWalletSheetDismissRequested,
        content = CreateWalletUM(
            cardOrRing = WalletOptionUM(
                icon = WalletOptionUM.Icon.Tinted(Icons.ic_logo_tangem_20),
                title = resourceReference(CoreResR.string.introduction_create_wallet_hardware_title),
                description = resourceReference(CoreResR.string.introduction_create_wallet_hardware_description),
                isEnabled = !isCreatingMobileWallet && !isSigningInSocially,
                onClick = ::onTangemCardOrRingClick,
            ),
            socialLogin = socialLoginHandler.createWalletOption(
                isEnabled = !isCreatingMobileWallet && !isSigningInSocially,
                isLoading = isSigningInSocially,
            ) { provider ->
                if (isCreateWalletSheetShown() && !isCreatingMobileWallet && !isSigningInSocially) {
                    onSocialLoginClick(provider, AnalyticsParam.ScreensSources.CreateWallet)
                }
            },
            seedPhrase = WalletOptionUM(
                icon = WalletOptionUM.Icon.Tinted(Icons.ic_wallet_plus_20),
                title = resourceReference(CoreResR.string.introduction_create_wallet_seed_phrase_title),
                description = resourceReference(CoreResR.string.introduction_create_wallet_seed_phrase_description),
                isEnabled = !isSigningInSocially,
                isLoading = isCreatingMobileWallet,
                onClick = ::onCreateSeedPhraseWalletClick,
            ),
            onCloseClick = ::onCreateWalletSheetCloseClicked,
        ),
    )

    private fun onCreateWalletSheetDismissRequested() {
        if (isSigningInSocially) return
        reportCreateWalletSheetDismissed(IntroductionProcess.SheetDismissed.DismissReason.Dismissed)
    }

    private fun onCreateWalletSheetCloseClicked() {
        if (isSigningInSocially) return
        reportCreateWalletSheetDismissed(IntroductionProcess.SheetDismissed.DismissReason.CloseButton)
    }

    private fun reportCreateWalletSheetDismissed(reason: IntroductionProcess.SheetDismissed.DismissReason) {
        if (!isCreateWalletSheetShown()) return
        analyticsEventHandler.send(
            IntroductionProcess.SheetDismissed(
                sheet = IntroductionProcess.SheetDismissed.Sheet.CreateWallet,
                reason = reason,
            ),
        )
        onBottomSheetDismissed()
    }

    /** Keeps the content so the sheet can play its exit animation instead of vanishing. */
    private fun onBottomSheetDismissed() {
        uiState.update { it.copy(bottomSheetConfig = it.bottomSheetConfig?.copy(isShown = false)) }
        onScreenCoverChanged()
    }

    private fun onCreateWalletSheetCollapsed() {
        stories.onSheetCollapsed()
        createWalletSheetCollapsed.tryEmit(Unit)
    }

    /**
     * The sheet is an overlay of the host window, so it outlives the composition of the screen that opened it and
     * would hang over the wallet for the length of its collapse. The stack swaps once it is gone.
     */
    private suspend fun collapseCreateWalletSheet() {
        if (!isCreateWalletSheetShown()) return
        onBottomSheetDismissed()
        withTimeoutOrNull(SHEET_COLLAPSE_TIMEOUT) { createWalletSheetCollapsed.first() }
    }

    private fun onSocialLoginClick(provider: SocialLoginProvider, source: AnalyticsParam.ScreensSources) {
        analyticsEventHandler.send(SocialLoginAnalyticsEvents.ButtonContinue(provider = provider, source = source))
        // Checked before the account chooser: failing later ends a whole sign-in on a generic error.
        if (!ensureHotWalletCreationSupported()) {
            analyticsEventHandler.send(SocialLoginAnalyticsEvents.MinOsNotSupported())
            onBottomSheetDismissed()
            haveWalletSheet.dismiss()
            return
        }
        setSigningInSocially(isSigningIn = true)
        socialLoginHandler.start(
            scope = modelScope,
            provider = provider,
            host = SocialLoginHost(),
        )
    }

    private fun setSigningInSocially(isSigningIn: Boolean) {
        isSigningInSocially = isSigningIn
        refreshOpenSheets()
        onScreenCoverChanged()
    }

    private fun refreshOpenSheets() {
        uiState.update { state ->
            val config = state.bottomSheetConfig?.let { createWalletBottomSheetConfig().copy(isShown = it.isShown) }
            state.copy(bottomSheetConfig = config)
        }
        haveWalletSheet.refreshOptions()
    }

    private inner class SocialLoginHost : IntroductionSocialLoginHandler.Host {

        /**
         * The tapped row already spins in the sheet, so a bare loader would only swap the sheet for the same
         * spinner on a blank screen. The sheet steps aside for the first surface that says something, and the
         * flag holds the welcome screen shut after it.
         */
        override fun onProgress(progress: SocialLoginProgressUM?) {
            if (progress == SocialLoginProgressUM.Loader && isAnySheetShown()) return
            if (progress != null) dismissSheets()
            uiState.update { it.copy(socialLoginProgress = progress) }
        }

        override fun onConsent(consent: SocialLoginConsentUM?) {
            if (consent != null) dismissSheets()
            uiState.update { it.copy(socialLoginConsent = consent) }
        }

        private fun dismissSheets() {
            if (!isAnySheetShown()) return
            onBottomSheetDismissed()
            haveWalletSheet.dismiss()
        }

        override fun onFinished() {
            if (isSigningInSocially) setSigningInSocially(isSigningIn = false)
        }
    }

    private fun onTangemCardOrRingClick() {
        if (!isCreateWalletSheetShown() || isCreatingMobileWallet || isSigningInSocially) return
        analyticsEventHandler.send(IntroductionProcess.ButtonHardwareWallet())
        onBottomSheetDismissed()
        stories.openAfterSheetCollapse()
    }

    fun onStoryResult(result: StoriesV2Result) = stories.onResult(result)

    fun onStoryAction(action: StoriesV2PendingAction) = stories.onAction(action)

    override fun scanCardFromStory() {
        analyticsEventHandler.send(IntroductionProcess.ButtonScanCard(AnalyticsParam.ScreensSources.Intro))
        launchCardScan(onNavigatedAway = ::onScanNavigatedAway, onFailed = stories::onScanFailed)
    }

    private fun launchCardScan(onNavigatedAway: () -> Unit, onFailed: () -> Unit) {
        modelScope.launch {
            isScanningCard = true
            try {
                cardScanner.scanAndOpenWallet(
                    analyticsSource = AnalyticsParam.ScreensSources.Intro,
                    onNavigatedAway = onNavigatedAway,
                    onFailed = onFailed,
                )
            } finally {
                isScanningCard = false
                onScreenCoverChanged()
            }
        }
    }

    private fun onScanNavigatedAway() {
        stories.onScanNavigatedAway()
        onTerminalFlowEntered()
    }

    private fun onCreateSeedPhraseWalletClick() {
        if (!isCreateWalletSheetShown() || isCreatingMobileWallet || isSigningInSocially) return
        // Released only if no wallet gets saved: a saved wallet installs its own context in place of this one.
        trackingContextProxy.addHotWalletContext()
        analyticsEventHandler.send(
            onboardingAnalyticsEvents.buttonMobileWallet(
                source = AnalyticsParam.ScreensSources.CreateWalletIntro.value,
            ),
        )
        if (!ensureHotWalletCreationSupported()) {
            onBottomSheetDismissed()
            trackingContextProxy.removeContext()
            return
        }
        setMobileWalletCreating(isCreating = true)
        modelScope.launch {
            mobileWalletCreator.createAndOpen(
                source = AnalyticsParam.ScreensSources.CreateWalletIntro,
                beforeOpen = ::collapseCreateWalletSheet,
                onFailed = {
                    trackingContextProxy.removeContext()
                    setMobileWalletCreating(isCreating = false)
                },
            )
        }
    }

    private fun setMobileWalletCreating(isCreating: Boolean) {
        isCreatingMobileWallet = isCreating
        uiState.update { state ->
            val config = state.bottomSheetConfig?.let { createWalletBottomSheetConfig().copy(isShown = it.isShown) }
            state.copy(bottomSheetConfig = config)
        }
        onScreenCoverChanged()
    }

    private fun onIHaveWalletClick() {
        if (isAnySheetShown() || stories.isOpening || isWalletFlowRunning()) return
        analyticsEventHandler.send(IntroductionProcess.ButtonIHaveWallet())
        haveWalletSheet.open()
    }

    private fun onBuyTangemClick() {
        if (isAnySheetShown() || isWalletFlowRunning() || isStoryOnScreen()) return
        store.open()
    }

    private fun isWalletFlowRunning(): Boolean = isCreatingMobileWallet || isScanningCard || isSigningInSocially

    private fun isStoryOnScreen(): Boolean = stories.isOpening || stories.isShown

    private fun isAnySheetShown(): Boolean = isCreateWalletSheetShown() || isHaveWalletSheetShown()

    /**
     * A dismissed sheet keeps its dialog composed and interactive until the collapse ends, so a tap landing on a
     * row after the close button still reaches it. Every row that acts checks the flag first.
     */
    private fun isCreateWalletSheetShown(): Boolean = uiState.value.bottomSheetConfig?.isShown == true

    private fun isHaveWalletSheetShown(): Boolean = haveWalletSheet.isShown

    override fun updateHaveWalletSheetConfig(transform: (TangemBottomSheetConfig?) -> TangemBottomSheetConfig?) {
        uiState.update { it.copy(haveWalletBottomSheetConfig = transform(it.haveWalletBottomSheetConfig)) }
        onScreenCoverChanged()
    }

    /** The sheet row reports itself as `Button - Sign In With Card`; `Button - Scan Card` belongs to the story. */
    override fun scanCardForExistingWallet() {
        launchCardScan(onNavigatedAway = ::onTerminalFlowEntered, onFailed = {})
    }

    override fun onTerminalFlowEntered() {
        isVideoRestartPendingResume = true
    }

    override fun ensureHotWalletCreationSupported(): Boolean {
        if (isHotWalletCreationSupported()) return true
        uiMessageSender.send(hotWalletCreationNotSupportedDialog(isHotWalletCreationSupported.getLeastVersionName()))
        return false
    }

    private companion object {
        val SHEET_COLLAPSE_TIMEOUT = 600.milliseconds

        /** Must match `R.raw.introduction_background`: a file of another size is only logged. */
        val BACKGROUND_VIDEO_SIZE = VideoFrameSize(width = 1080, height = 1920)
    }
}