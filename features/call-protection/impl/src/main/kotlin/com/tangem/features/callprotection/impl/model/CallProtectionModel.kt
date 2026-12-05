package com.tangem.features.callprotection.impl.model

import arrow.core.getOrElse
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.callprotection.impl.CallProtectionFeatureToggles
import com.tangem.features.callprotection.impl.analytics.CallProtectionAnalyticsEvent
import com.tangem.features.callprotection.impl.detector.ActiveCallDetector
import com.tangem.features.callprotection.impl.ui.state.CallProtectionUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@Suppress("LongParameterList")
@ModelScoped
internal class CallProtectionModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val activeCallDetector: ActiveCallDetector,
    private val featureToggles: CallProtectionFeatureToggles,
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val router: Router,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    private val warningState = MutableStateFlow(
        CallProtectionUM(
            isBannerVisible = false,
            isWarningShown = false,
            isContactSupportAvailable = false,
            onBannerClick = ::onBannerClick,
            onWarningDismiss = ::onWarningDismiss,
            onGotItClick = ::onGotItClick,
            onContactSupportClick = ::onContactSupportClick,
        ),
    )

    // The toggle is re-read on every subscription, so the Tester Menu switch applies once the app is reopened
    private val isCallActive: Flow<Boolean> = flow {
        if (featureToggles.isCallProtectionEnabled) emitAll(activeCallDetector.isCallActive) else emit(false)
    }
        .distinctUntilChanged()
        .onEach { isCallActive ->
            if (isCallActive) {
                analyticsEventHandler.send(CallProtectionAnalyticsEvent.BannerShown())
            } else {
                warningState.update { it.copy(isWarningShown = false) }
            }
        }

    // Detection runs only while the UI collects the state, i.e. while the app is visible
    val state: StateFlow<CallProtectionUM> = combine(warningState, isCallActive) { state, isCallActive ->
        state.copy(isBannerVisible = isCallActive)
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.WhileSubscribed(stopTimeout = STOP_DETECTION_DELAY),
        initialValue = warningState.value,
    )

    private fun onBannerClick() {
        val hasSelectedWallet = getSelectedWalletSyncUseCase().isRight()
        warningState.update { it.copy(isWarningShown = true, isContactSupportAvailable = hasSelectedWallet) }
        analyticsEventHandler.send(CallProtectionAnalyticsEvent.DescriptionShown())
    }

    private fun onWarningDismiss() {
        warningState.update { it.copy(isWarningShown = false) }
    }

    private fun onGotItClick() {
        analyticsEventHandler.send(CallProtectionAnalyticsEvent.GotItClicked())
        onWarningDismiss()
    }

    private fun onContactSupportClick() {
        analyticsEventHandler.send(CallProtectionAnalyticsEvent.SupportClicked())
        onWarningDismiss()
        modelScope.launch {
            val userWallet = getSelectedWalletSyncUseCase().getOrNull() ?: return@launch
            val metaInfo = getWalletMetaInfoUseCase(userWallet.walletId).getOrElse { error ->
                TangemLogger.e("Call protection: failed to get wallet meta info for support chat", error)
                return@launch
            }
            router.push(UsedeskFeatureEntry(walletMetaInfo = metaInfo))
        }
    }

    private companion object {
        val STOP_DETECTION_DELAY = 5.seconds
    }
}