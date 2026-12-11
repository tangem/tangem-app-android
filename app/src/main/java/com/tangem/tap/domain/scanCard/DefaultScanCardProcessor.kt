package com.tangem.tap.domain.scanCard

import com.tangem.common.core.TangemError
import com.tangem.common.core.TangemSdkError
import com.tangem.common.doOnFailure
import com.tangem.common.doOnSuccess
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.toWrappedList
import com.tangem.core.ui.message.dialog.Dialogs
import com.tangem.domain.card.ScanCardProcessor
import com.tangem.domain.card.ScanFailsCounter
import com.tangem.domain.card.common.util.twinsIsTwinned
import com.tangem.domain.card.models.ScanConfig
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.onboarding.WasTwinsOnboardingShownUseCase
import com.tangem.features.onboarding.v2.analytics.ExternalOnboardingAnalyticsEvents
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.sdk.extensions.localizedDescriptionRes
import com.tangem.tap.features.onboarding.OnboardingHelper
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.extensions.DELAY_SDK_DIALOG_CLOSE
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Suppress("LongParameterList")
internal class DefaultScanCardProcessor @Inject constructor(
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val onboardingAnalyticsEvents: ExternalOnboardingAnalyticsEvents,
    private val trackingContextProxy: TrackingContextProxy,
    private val scanFailsCounter: ScanFailsCounter,
    private val router: Router,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val wasTwinsOnboardingShownUseCase: WasTwinsOnboardingShownUseCase,
    private val onboardingHelper: OnboardingHelper,
    private val tangemSdkManager: TangemSdkManager,
    private val appCoroutineScope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatcherProvider,
) : ScanCardProcessor {

    override suspend fun scan(config: ScanConfig) {
        val callback = config.callback

        withContext(dispatchers.main) {
            callback.onProgressStateChange(showProgress = true)

            if (config.shouldUpdateCardIdDisplayFormat) {
                tangemSdkManager.changeDisplayedCardIdNumbersCount(null)
            }

            val result = tangemSdkManager.scanProduct(
                cardId = config.cardId,
                allowsRequestAccessCodeFromRepository = config.canRequestAccessCodeFromRepository,
                shouldCheckIsAlreadyActivated = config.shouldConfirmWalletOwnership,
                source = config.analyticsSource,
            )

            result
                .doOnFailure { error ->
                    if (config.shouldTrackScanFails) {
                        scanFailsCounter.onScanFailure(
                            isUserCancelled = error is TangemSdkError.UserCancelled,
                            source = config.analyticsSource,
                        )
                    }

                    onScanFailure(
                        analyticsSource = config.analyticsSource,
                        error = error,
                        onFailure = callback::onFailure,
                        onCancel = {
                            appCoroutineScope.launch(dispatchers.main) {
                                callback.onProgressStateChange(showProgress = false)
                                callback.onCardVerificationFailed()
                            }
                        },
                    )
                }
                .doOnSuccess { scanResponse ->
                    if (config.shouldTrackScanFails) scanFailsCounter.reset()

                    if (config.shouldUpdateCardIdDisplayFormat) {
                        tangemSdkManager.changeDisplayedCardIdNumbersCount(scanResponse)
                    }

                    if (config.shouldLaunchOnboarding) {
                        onScanSuccess(
                            scanResponse = scanResponse,
                            onProgressStateChange = callback::onProgressStateChange,
                            onSuccess = callback::onSuccess,
                            onWalletNotCreated = callback::onOnboardingRequired,
                        )
                    } else {
                        callback.onSuccess(scanResponse)
                    }
                }
        }
    }

    private suspend fun onScanFailure(
        analyticsSource: AnalyticsParam.ScreensSources,
        error: TangemError,
        onFailure: suspend (TangemError) -> Unit,
        onCancel: () -> Unit,
    ) {
        if (error is TangemSdkError.CardVerificationFailed) {
            showCardVerificationFailedDialog(analyticsSource = analyticsSource, error = error, onClosed = onCancel)
        } else {
            onFailure(error)
        }
    }

    private fun showCardVerificationFailedDialog(
        analyticsSource: AnalyticsParam.ScreensSources,
        error: TangemSdkError.CardVerificationFailed,
        onClosed: () -> Unit,
    ) {
        analyticsEventHandler.send(event = onboardingAnalyticsEvents.offlineAttestationFailed(analyticsSource))

        val resource = error.localizedDescriptionRes()
        val resId = resource.resId ?: R.string.common_unknown_error
        val resArgs = resource.args.map { it.value }

        uiMessageSender.send(
            message = Dialogs.cardVerificationFailed(
                errorDescription = resourceReference(id = resId, resArgs.toWrappedList()),
                onRequestSupport = {
                    appCoroutineScope.launch(dispatchers.main) {
                        onClosed()

                        analyticsEventHandler.send(event = Basic.ButtonSupport(source = analyticsSource))
                        sendFeedbackEmailUseCase.invoke(
                            type = FeedbackEmailType.CardAttestationFailed,
                        )
                    }
                },
                onCancelClick = { onClosed() },
            ),
        )
    }

    private suspend fun onScanSuccess(
        scanResponse: ScanResponse,
        onProgressStateChange: suspend (showProgress: Boolean) -> Unit,
        onWalletNotCreated: suspend () -> Unit,
        onSuccess: suspend (ScanResponse) -> Unit,
    ) {
        val onboardingRoute = resolveOnboardingRoute(scanResponse)

        if (onboardingRoute != null) {
            onWalletNotCreated()
            navigateTo(route = onboardingRoute, onProgressStateChange = onProgressStateChange)
        } else {
            delay(DELAY_SDK_DIALOG_CLOSE)
            onSuccess(scanResponse)
        }
    }

    /** Returns the onboarding route if the scanned card needs it, and sets the analytics context of the card */
    private suspend fun resolveOnboardingRoute(scanResponse: ScanResponse): OnboardingFeatureEntry? {
        if (onboardingHelper.isOnboardingCase(scanResponse)) {
            trackingContextProxy.addContext(scanResponse)
            return OnboardingFeatureEntry(scanResponse = scanResponse, mode = OnboardingFeatureEntry.Mode.Onboarding)
        }

        trackingContextProxy.setContext(scanResponse)

        val wasTwinsOnboardingShown = wasTwinsOnboardingShownUseCase.invokeSync()

        return if (scanResponse.twinsIsTwinned() && !wasTwinsOnboardingShown) {
            OnboardingFeatureEntry(scanResponse = scanResponse, mode = OnboardingFeatureEntry.Mode.WelcomeOnlyTwin)
        } else {
            null
        }
    }

    private suspend fun navigateTo(
        route: FeatureEntry,
        onProgressStateChange: suspend (showProgress: Boolean) -> Unit,
    ) {
        delay(DELAY_SDK_DIALOG_CLOSE)
        router.push(route)
        onProgressStateChange(false)
    }
}