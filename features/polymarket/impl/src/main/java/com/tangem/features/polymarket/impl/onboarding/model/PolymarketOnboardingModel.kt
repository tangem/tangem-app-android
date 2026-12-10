package com.tangem.features.polymarket.impl.onboarding.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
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
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.interactor.CheckNewPolymarketAccountAllowedInteractor
import com.tangem.domain.polymarket.interactor.ResolvePolymarketEntryInteractor
import com.tangem.domain.polymarket.interactor.RunPolymarketOnboardingInteractor
import com.tangem.domain.polymarket.model.PolymarketEntry
import com.tangem.domain.polymarket.model.PolymarketNewAccountAllowance
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.stories.GetStoryContentUseCase
import com.tangem.domain.stories.ShouldShowStoriesInteractor
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.R as PolymarketR
import com.tangem.features.polymarket.impl.common.PolymarketLegalUrls
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.analytics.toAccountSetupAnalyticsEvent
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkGate
import com.tangem.features.polymarket.impl.fasttrading.PolymarketOnboardingFastTradingHandover
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.onboarding.PolymarketOnboardingBottomSheetConfig
import com.tangem.features.polymarket.impl.onboarding.story.PolymarketRemoteOnboardingStory
import com.tangem.features.polymarket.impl.onboarding.ui.state.PolymarketOnboardingUM
import com.tangem.features.polymarket.impl.onboarding.walletchoice.model.PolymarketOnlyWalletFinder
import com.tangem.features.polymarket.impl.onboarding.walletchoice.model.PolymarketOnlyWalletFinder.WalletOffer
import com.tangem.features.polymarket.impl.onboarding.walletchoice.model.PolymarketWalletChoiceModel
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Model of the entry gate. The wallet is already settled by `PolymarketEntryModel`, or — when the gate opens
 * without one — picked from Welcome, which then goes on with that wallet without showing itself again.
 *
 * Opening the gate prompts for nothing: an undetermined wallet lands on Welcome with an idle button rather than
 * an unasked-for card prompt, and the full decision is taken when the user presses it.
 */
@ModelScoped
@Suppress("LongParameterList")
internal class PolymarketOnboardingModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val urlOpener: UrlOpener,
    private val messageSender: UiMessageSender,
    private val checkNewPolymarketAccountAllowed: CheckNewPolymarketAccountAllowedInteractor,
    private val resolvePolymarketEntryInteractor: ResolvePolymarketEntryInteractor,
    private val runPolymarketOnboardingInteractor: RunPolymarketOnboardingInteractor,
    private val shouldShowStoriesInteractor: ShouldShowStoriesInteractor,
    private val getStoryContentUseCase: GetStoryContentUseCase,
    private val imagePreloader: ImagePreloader,
    private val featureToggles: PolymarketFeatureToggles,
    private val fastTradingHandover: PolymarketOnboardingFastTradingHandover,
    private val remoteOnboardingStory: PolymarketRemoteOnboardingStory,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val walletLinkGate: PolymarketWalletLinkGate,
    private val onlyWalletFinder: PolymarketOnlyWalletFinder,
    videoFactory: LoopingVideoController.Factory,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model(), PolymarketWalletChoiceModel.Callback {

    private val params = paramsContainer.require<PolymarketOnboardingParams>()
    private val entrySourceConsumer = params.entrySourceConsumer

    val bottomSheetNavigation = SlotNavigation<PolymarketOnboardingBottomSheetConfig>()

    private val umFactory = PolymarketOnboardingUMFactory(
        onPolymarketTermsClick = { urlOpener.openUrl(PolymarketLegalUrls.polymarketTerms) },
        onTangemTermsClick = { urlOpener.openUrl(PolymarketLegalUrls.TANGEM_TERMS) },
        onRegionRestrictionsDismiss = ::dismissRegionRestrictions,
        onFastTradingToggle = ::toggleFastTrading,
        onFastTradingFaqShown = ::setFastTradingFaqShown,
        isFastTradingOffered = { featureToggles.isPolymarketFastOrdersEnabled },
    )

    val uiState: StateFlow<PolymarketOnboardingUM>
        field = MutableStateFlow<PolymarketOnboardingUM>(PolymarketOnboardingUM.Resolving)

    private val onboardingJob = JobHolder()

    private var storyContentPrefetch: Deferred<Boolean>? = null

    private var isRemoteStoryReady = false

    private val heroVideo = videoFactory.create(
        scope = modelScope,
        videoRes = PolymarketR.raw.polymarket_welcome_background,
        frameSize = HERO_VIDEO_SIZE,
        diagnosticsSubject = "Polymarket welcome video",
    )

    val heroVideoState: StateFlow<LoopingVideoState>
        get() = heroVideo.state

    init {
        val userWalletId = params.userWalletId
        if (userWalletId != null) resolveEntry(userWalletId) else openWalletChoiceWelcome()
    }

    fun onCloseClick() {
        router.pop()
    }

    fun setHeroVideoRunning(isRunning: Boolean) {
        heroVideo.setRunning(isRunning = isRunning)
    }

    override fun onDestroy() {
        heroVideo.release()
        super.onDestroy()
    }

    override fun onWalletChosen(userWalletId: UserWalletId, isAdded: Boolean) {
        bottomSheetNavigation.dismiss()
        startWithWallet(userWalletId = userWalletId, isAdded = isAdded)
    }

    private fun startWithWallet(userWalletId: UserWalletId, isAdded: Boolean) {
        val current = uiState.value as? PolymarketOnboardingUM.Action ?: return
        if (current.isInProgress) return

        uiState.value = current.copyInProgress(isInProgress = true)

        modelScope.launch {
            if (!walletLinkGate.ensureLinked(userWalletId)) {
                TangemLogger.i("Onboarding: chosen wallet $userWalletId not linked; staying on Welcome")
                stopStarting()
                return@launch
            }

            // "Added" is this device's record only: the BFF may have demoted the account or a 401 dropped the
            // credentials since, so the wallet passes the gate's own resolution rather than going straight to Main
            if (isAdded) {
                resolveEntry(userWalletId)
            } else {
                params.walletContextActivator.activateWalletContext(userWalletId)
                setUpAccount(userWalletId)
            }
        }.saveIn(onboardingJob)
    }

    override fun onWalletChoiceDismiss() {
        bottomSheetNavigation.dismiss()
    }

    private fun openWalletChoiceWelcome() {
        uiState.value = umFactory.welcome(onActionClick = ::openWalletChoice)
        analyticsEventHandler.send(PredictionsAnalyticsEvent.OnboardingScreenOpened(source = params.welcomeSource))
        prefetchStory()
    }

    private fun openWalletChoice() {
        val current = uiState.value as? PolymarketOnboardingUM.Action ?: return
        if (current.isInProgress) return

        modelScope.launch {
            when (val offer = onlyWalletFinder.find()) {
                WalletOffer.None -> reportFailure()
                is WalletOffer.Only -> startWithWallet(userWalletId = offer.userWalletId, isAdded = offer.isAdded)
                WalletOffer.Choice -> bottomSheetNavigation.activate(PolymarketOnboardingBottomSheetConfig.WalletChoice)
            }
        }
    }

    private fun resolveEntry(userWalletId: UserWalletId) {
        modelScope.launch {
            val result = resolvePolymarketEntryInteractor.withoutPrompting(userWalletId)

            // The use case reports cancellation as a failure rather than propagating it, so a gate the user has
            // already left would otherwise report itself — and the snackbar is global, landing on their new screen.
            ensureActive()

            result.fold(
                ifLeft = {
                    uiState.value = umFactory.welcome(onActionClick = { startOnboarding(userWalletId) })
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                    )
                    reportFailure()
                },
                ifRight = { entry -> renderEntry(entry, userWalletId) },
            )
        }
    }

    private fun renderEntry(entry: PolymarketEntry, userWalletId: UserWalletId) {
        val onActionClick = { startOnboarding(userWalletId) }
        when (entry) {
            is PolymarketEntry.Onboard -> {
                uiState.value = umFactory.welcome(
                    onActionClick = onActionClick,
                    actionButtonText = umFactory.startButtonText(status = entry.status),
                )
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                )
                prefetchStory()
            }
            PolymarketEntry.Undetermined -> {
                uiState.value = umFactory.welcome(onActionClick = onActionClick)
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                )
                prefetchStory()
            }
            PolymarketEntry.Reconnect -> {
                uiState.value = umFactory.reconnect(onActionClick = onActionClick)
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                )
            }
            PolymarketEntry.Onboarded -> openFeed(userWalletId)
        }
    }

    private fun startOnboarding(userWalletId: UserWalletId) {
        val current = uiState.value as? PolymarketOnboardingUM.Action ?: return
        if (current.isInProgress) return

        uiState.value = current.copyInProgress(isInProgress = true)

        modelScope.launch { setUpAccount(userWalletId) }.saveIn(onboardingJob)
    }

    private suspend fun CoroutineScope.setUpAccount(userWalletId: UserWalletId) {
        val allowance = checkNewPolymarketAccountAllowed(userWalletId)

        ensureActive()

        allowance.toAccountSetupAnalyticsEvent()?.let(analyticsEventHandler::send)

        when (allowance) {
            PolymarketNewAccountAllowance.ALLOWED -> Unit
            PolymarketNewAccountAllowance.REGION_BLOCKED -> {
                showRegionRestrictions()
                return
            }
            PolymarketNewAccountAllowance.UNDETERMINED -> {
                stopStarting()
                reportRetryableFailure(
                    message = resourceReference(R.string.prediction_onboarding_error_region_unknown),
                    userWalletId = userWalletId,
                )
                return
            }
        }

        runOnboarding(userWalletId)
    }

    private fun showRegionRestrictions() {
        if (uiState.value is PolymarketOnboardingUM.Welcome) {
            updateWelcome { it.copy(isInProgress = false, isRegionRestrictionsShown = true) }
            return
        }

        stopStarting()
        messageSender.send(regionRestrictionsMessage())
    }

    private fun dismissRegionRestrictions() {
        updateWelcome { it.copy(isRegionRestrictionsShown = false) }
    }

    private suspend fun CoroutineScope.runOnboarding(userWalletId: UserWalletId) {
        val isFastTradingRequested = (uiState.value as? PolymarketOnboardingUM.Welcome)?.fastTrading?.isEnabled == true
        var isResultReported = false

        runPolymarketOnboardingInteractor(userWalletId, isFastTradingRequested).collect { progress ->
            ensureActive()
            if (!isResultReported) {
                progress.toAccountSetupAnalyticsEvent()?.let { event ->
                    isResultReported = true
                    analyticsEventHandler.send(event)
                }
            }
            render(progress, userWalletId)
        }

        if (!isResultReported) {
            ensureActive()
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.AccountSetupResult(
                    result = PredictionsAnalytics.AccountSetupResult.Canceled,
                ),
            )
        }
    }

    private fun toggleFastTrading(isEnabled: Boolean) {
        updateWelcome { welcome ->
            val fastTrading = welcome.fastTrading?.copy(isEnabled = isEnabled)
            if (welcome.isInProgress) welcome else welcome.copy(fastTrading = fastTrading)
        }
    }

    private fun setFastTradingFaqShown(isShown: Boolean) {
        updateWelcome { welcome -> welcome.copy(fastTrading = welcome.fastTrading?.copy(isFaqShown = isShown)) }
    }

    private fun render(progress: PolymarketOnboardingProgress, userWalletId: UserWalletId) {
        when (progress) {
            PolymarketOnboardingProgress.AwaitingSignature,
            is PolymarketOnboardingProgress.Working,
            -> updateAction { it.copyInProgress(isInProgress = true) }
            is PolymarketOnboardingProgress.Ready -> {
                fastTradingHandover.accept(userWalletId, progress.fastTrading)
                completeOnboarding(userWalletId = userWalletId, isNewAccount = progress.isNewAccount)
            }
            is PolymarketOnboardingProgress.Failed -> {
                stopStarting()
                reportFailure(failure = progress, userWalletId = userWalletId)
            }
        }
    }

    private fun stopStarting() {
        updateAction { it.copyInProgress(isInProgress = false) }
    }

    private fun updateAction(update: (PolymarketOnboardingUM.Action) -> PolymarketOnboardingUM.Action) {
        val current = uiState.value as? PolymarketOnboardingUM.Action ?: return
        uiState.value = update(current)
    }

    /** Leaves the state alone unless the gate is showing Welcome — the only state these updates apply to. */
    private fun updateWelcome(update: (PolymarketOnboardingUM.Welcome) -> PolymarketOnboardingUM.Welcome) {
        val current = uiState.value as? PolymarketOnboardingUM.Welcome ?: return
        uiState.value = update(current)
    }

    private fun reportFailure() {
        messageSender.send(SnackbarMessage(resourceReference(R.string.common_something_went_wrong)))
    }

    private fun reportFailure(failure: PolymarketOnboardingProgress.Failed, userWalletId: UserWalletId) {
        val message = failure.error.toFailureMessage() ?: return

        if (failure.isRetryable) {
            reportRetryableFailure(message = message, userWalletId = userWalletId)
        } else {
            messageSender.send(DialogMessage(message = message))
        }
    }

    private fun reportRetryableFailure(message: TextReference, userWalletId: UserWalletId) {
        messageSender.send(retryableOnboardingFailureMessage(message = message) { startOnboarding(userWalletId) })
    }

    private fun openFeed(userWalletId: UserWalletId, isAfterOnboarding: Boolean = false) {
        if (isAfterOnboarding) params.entrySourceConsumer.setNext(PredictionsAnalytics.EntrySource.Onboarding)
        router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId))
    }

    private fun completeOnboarding(userWalletId: UserWalletId, isNewAccount: Boolean) {
        modelScope.launch {
            if (isNewAccount) messageSender.send(accountCreatedMessage())

            when {
                !isNewAccount -> openFeed(userWalletId, isAfterOnboarding = true)
                isRemoteStoryReady -> openFeedWithRemoteStoryIfNotShown(userWalletId)
                isStoryAvailable() -> {
                    router.push(StoriesFeatureEntry(storyId = STORY_ID, screenSource = STORY_SOURCE))
                    openFeed(userWalletId, isAfterOnboarding = true)
                }
                else -> openFeed(userWalletId, isAfterOnboarding = true)
            }
        }
    }

    private suspend fun openFeedWithRemoteStoryIfNotShown(userWalletId: UserWalletId) {
        if (!shouldShowStoriesInteractor.isNotShownYet(STORY_ID)) {
            openFeed(userWalletId, isAfterOnboarding = true)
            return
        }

        remoteOnboardingStory.markLegacyStoryShown()
        params.entrySourceConsumer.setNext(PredictionsAnalytics.EntrySource.Onboarding)
        router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), PolymarketRoute.OnboardingStory)
    }

    private fun prefetchStory() {
        storyContentPrefetch = modelScope.async { fetchStoryContent() }
        modelScope.launch { isRemoteStoryReady = remoteOnboardingStory.load() }
    }

    private suspend fun isStoryAvailable(): Boolean = withTimeoutOrNull(STORY_AVAILABILITY_TIMEOUT) {
        val isPrefetched = storyContentPrefetch?.await() == true

        if (!isPrefetched) fetchStoryContent()

        shouldShowStoriesInteractor.invokeSync(STORY_ID)
    } == true

    private suspend fun fetchStoryContent(): Boolean {
        val story = getStoryContentUseCase.invokeSync(id = STORY_ID, refresh = true).getOrNull() ?: return false

        story.getImageUrls().forEach(imagePreloader::preload)

        return true
    }

    private companion object {
        val STORY_ID = StoryContentIds.STORY_POLYMARKET_ONBOARDING.id
        val STORY_SOURCE = AnalyticsParam.ScreensSources.Onboarding.value
        val STORY_AVAILABILITY_TIMEOUT = 1.seconds
        val HERO_VIDEO_SIZE = VideoFrameSize(width = 1080, height = 1632)
    }
}