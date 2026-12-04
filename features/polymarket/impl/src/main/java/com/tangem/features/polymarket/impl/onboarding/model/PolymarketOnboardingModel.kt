package com.tangem.features.polymarket.impl.onboarding.model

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
import com.tangem.core.ui.R as CoreUiR
import com.tangem.core.ui.coil.ImagePreloader
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.interactor.CheckNewPolymarketAccountAllowedInteractor
import com.tangem.domain.polymarket.interactor.ResolvePolymarketEntryInteractor
import com.tangem.domain.polymarket.interactor.RunPolymarketOnboardingInteractor
import com.tangem.domain.polymarket.model.PolymarketEntry
import com.tangem.domain.polymarket.model.PolymarketNewAccountAllowance
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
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
import com.tangem.features.polymarket.impl.fasttrading.PolymarketOnboardingFastTradingHandover
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.onboarding.story.PolymarketRemoteOnboardingStory
import com.tangem.features.polymarket.impl.onboarding.ui.state.PolymarketOnboardingUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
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
 * Model of the entry gate. The wallet is already settled by `PolymarketEntryModel`.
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
    videoFactory: LoopingVideoController.Factory,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<PolymarketOnboardingParams>()
    private val userWalletId: UserWalletId = params.userWalletId
    private val entrySourceConsumer = params.entrySourceConsumer

    private val onPolymarketTermsClick: () -> Unit = {
        urlOpener.openUrl(PolymarketLegalUrls.polymarketTerms)
    }
    private val onTangemTermsClick: () -> Unit = { urlOpener.openUrl(PolymarketLegalUrls.TANGEM_TERMS) }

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
        resolveEntry()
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

    private fun resolveEntry() {
        modelScope.launch {
            val result = resolvePolymarketEntryInteractor.withoutPrompting(userWalletId)

            // The use case reports cancellation as a failure rather than propagating it, so a gate the user has
            // already left would otherwise report itself — and the snackbar is global, landing on their new screen.
            ensureActive()

            result.fold(
                ifLeft = {
                    uiState.value = welcome(isInProgress = false)
                    analyticsEventHandler.send(
                        PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                    )
                    reportFailure()
                },
                ifRight = { entry -> renderEntry(entry) },
            )
        }
    }

    private fun renderEntry(entry: PolymarketEntry) {
        when (entry) {
            is PolymarketEntry.Onboard -> {
                uiState.value = welcome(
                    isInProgress = false,
                    actionButtonText = startButtonText(status = entry.status),
                )
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                )
                prefetchStory()
            }
            PolymarketEntry.Undetermined -> {
                uiState.value = welcome(isInProgress = false)
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                )
                prefetchStory()
            }
            PolymarketEntry.Reconnect -> {
                uiState.value = reconnect()
                analyticsEventHandler.send(
                    PredictionsAnalyticsEvent.WelcomeScreenOpened(source = entrySourceConsumer.consume()),
                )
            }
            PolymarketEntry.Onboarded -> openFeed()
        }
    }

    private fun startOnboarding() {
        val current = uiState.value as? PolymarketOnboardingUM.Action ?: return
        if (current.isInProgress) return

        uiState.value = current.copyInProgress(isInProgress = true)

        modelScope.launch {
            val allowance = checkNewPolymarketAccountAllowed(userWalletId)

            ensureActive()

            allowance.toAccountSetupAnalyticsEvent()?.let(analyticsEventHandler::send)

            when (allowance) {
                PolymarketNewAccountAllowance.ALLOWED -> Unit
                PolymarketNewAccountAllowance.REGION_BLOCKED -> {
                    showRegionRestrictions()
                    return@launch
                }
                PolymarketNewAccountAllowance.UNDETERMINED -> {
                    stopStarting()
                    reportRetryableFailure(resourceReference(R.string.prediction_onboarding_error_region_unknown))
                    return@launch
                }
            }

            runOnboarding()
        }.saveIn(onboardingJob)
    }

    private fun showRegionRestrictions() {
        if (uiState.value is PolymarketOnboardingUM.Welcome) {
            updateWelcome { it.copy(isInProgress = false, isRegionRestrictionsShown = true) }
            return
        }

        stopStarting()
        messageSender.send(
            DialogMessage(
                title = resourceReference(R.string.prediction_region_restrictions_title),
                message = resourceReference(R.string.prediction_region_restrictions_subtitle),
            ),
        )
    }

    private fun dismissRegionRestrictions() {
        updateWelcome { it.copy(isRegionRestrictionsShown = false) }
    }

    private suspend fun CoroutineScope.runOnboarding() {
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
            render(progress)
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

    private fun render(progress: PolymarketOnboardingProgress) {
        when (progress) {
            PolymarketOnboardingProgress.AwaitingSignature,
            is PolymarketOnboardingProgress.Working,
            -> updateAction { it.copyInProgress(isInProgress = true) }
            is PolymarketOnboardingProgress.Ready -> {
                fastTradingHandover.accept(userWalletId, progress.fastTrading)
                completeOnboarding(isNewAccount = progress.isNewAccount)
            }
            is PolymarketOnboardingProgress.Failed -> {
                stopStarting()
                reportFailure(progress)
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

    private fun reportFailure(failure: PolymarketOnboardingProgress.Failed) {
        val message = failure.error.toFailureMessage() ?: return

        if (failure.isRetryable) {
            reportRetryableFailure(message)
        } else {
            messageSender.send(DialogMessage(message = message))
        }
    }

    private fun reportRetryableFailure(message: TextReference) {
        messageSender.send(
            DialogMessage(
                message = message,
                title = resourceReference(R.string.common_something_went_wrong),
                firstActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(R.string.alert_button_try_again),
                        onClick = ::startOnboarding,
                    )
                },
                secondActionBuilder = { cancelAction() },
            ),
        )
    }

    private fun welcome(
        isInProgress: Boolean,
        actionButtonText: TextReference = resourceReference(R.string.prediction_onboarding_start_button),
        isRegionRestrictionsShown: Boolean = false,
    ) = PolymarketOnboardingUM.Welcome(
        isInProgress = isInProgress,
        actionButtonText = actionButtonText,
        onActionClick = ::startOnboarding,
        onPolymarketTermsClick = onPolymarketTermsClick,
        onTangemTermsClick = onTangemTermsClick,
        isRegionRestrictionsShown = isRegionRestrictionsShown,
        onRegionRestrictionsDismiss = ::dismissRegionRestrictions,
        fastTrading = PolymarketOnboardingUM.FastTrading(
            isEnabled = true,
            onToggle = ::toggleFastTrading,
            isFaqShown = false,
            onInfoClick = { setFastTradingFaqShown(isShown = true) },
            onFaqDismiss = { setFastTradingFaqShown(isShown = false) },
        ).takeIf { featureToggles.isPolymarketFastOrdersEnabled },
    )

    private fun reconnect() = PolymarketOnboardingUM.Reconnect(
        isInProgress = false,
        actionButtonText = resourceReference(R.string.prediction_onboarding_reconnect_button),
        onActionClick = ::startOnboarding,
        onPolymarketTermsClick = onPolymarketTermsClick,
        onTangemTermsClick = onTangemTermsClick,
    )

    private fun startButtonText(status: PolymarketWalletStatus): TextReference = when (status) {
        PolymarketWalletStatus.NOT_CREATED -> resourceReference(R.string.prediction_onboarding_start_button)
        else -> resourceReference(R.string.common_continue)
    }

    private fun openFeed() {
        router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId))
    }

    private fun completeOnboarding(isNewAccount: Boolean) {
        modelScope.launch {
            if (isNewAccount) reportAccountCreated()

            when {
                !isNewAccount -> openFeed()
                isRemoteStoryReady -> openFeedWithRemoteStoryIfNotShown()
                isStoryAvailable() -> {
                    router.push(StoriesFeatureEntry(storyId = STORY_ID, screenSource = STORY_SOURCE))
                    openFeed()
                }
                else -> openFeed()
            }
        }
    }

    private suspend fun openFeedWithRemoteStoryIfNotShown() {
        if (!shouldShowStoriesInteractor.isNotShownYet(STORY_ID)) {
            openFeed()
            return
        }

        remoteOnboardingStory.markLegacyStoryShown()
        router.replaceAll(PolymarketRoute.Main(userWalletId = userWalletId), PolymarketRoute.OnboardingStory)
    }

    private fun reportAccountCreated() {
        messageSender.send(
            SnackbarMessage(
                message = resourceReference(R.string.account_create_success_message),
                startIconId = CoreUiR.drawable.ic_success_20,
                isIconTinted = false,
            ),
        )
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