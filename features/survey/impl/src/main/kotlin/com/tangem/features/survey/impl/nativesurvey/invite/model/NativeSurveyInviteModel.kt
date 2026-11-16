package com.tangem.features.survey.impl.nativesurvey.invite.model

import androidx.compose.runtime.Stable
import com.tangem.common.routing.AppRoute
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.survey.NativeSurveyInviteComponent
import com.tangem.features.survey.impl.nativesurvey.analytics.NativeSurveyAnalyticsEvent
import com.tangem.features.survey.impl.nativesurvey.analytics.NativeSurveyAnalyticsEvent.CloseMethod
import com.tangem.features.survey.impl.nativesurvey.invite.DefaultNativeSurveyInviteTrigger
import com.tangem.features.survey.impl.nativesurvey.invite.toEntry
import com.tangem.features.survey.impl.nativesurvey.invite.ui.state.NativeSurveyInviteUM
import com.tangem.features.survey.impl.nativesurvey.opener.NativeSurveyOpener
import com.tangem.features.survey.impl.nativesurvey.repository.NativeSurveyRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class NativeSurveyInviteModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val router: Router,
    private val opener: NativeSurveyOpener,
    private val repository: NativeSurveyRepository,
    private val trigger: DefaultNativeSurveyInviteTrigger,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val appCoroutineScope: AppCoroutineScope,
) : Model() {

    private val params = paramsContainer.require<NativeSurveyInviteComponent.Params>()
    private val invite = params.invite

    private var isShown = false
    private var isFinished = false

    val uiState: StateFlow<NativeSurveyInviteUM>
        field = MutableStateFlow(
            NativeSurveyInviteUM(
                isLoading = false,
                onShown = ::onShown,
                onCloseClick = { close(CloseMethod.CROSS) },
                onBack = { close(CloseMethod.SYSTEM_BACK) },
                onDismissRequest = { close(CloseMethod.SWIPE) },
                onShareClick = ::onShareClick,
            ),
        )

    fun dismiss() {
        params.onDismiss()
    }

    override fun onDestroy() {
        // The modal still plays its collapse after the slot drops it and then reports a dismissal, which isn't a close
        isFinished = true
        super.onDestroy()
    }

    private fun onShown() {
        if (isShown) return
        isShown = true

        analyticsEventHandler.send(
            NativeSurveyAnalyticsEvent.EntryShown(invite, DefaultNativeSurveyInviteTrigger.FLAG_KEY),
        )
        trigger.markShown()
    }

    /** Closing while the survey loads drops the opening, while the load itself goes on to fill the cache. */
    private fun close(method: CloseMethod) {
        if (isFinished) return
        isFinished = true

        analyticsEventHandler.send(
            NativeSurveyAnalyticsEvent.EntryClosed(invite, DefaultNativeSurveyInviteTrigger.FLAG_KEY, method),
        )
        appCoroutineScope.launch {
            val userWallet = getUserWalletUseCase(invite.userWalletId).getOrNull() ?: run {
                TangemLogger.e("Native survey: the wallet of survey ${invite.surveyId} is gone, the refusal is lost")
                return@launch
            }
            repository.refuseSheet(invite.toEntry(userWallet))
        }
        params.onDismiss()
    }

    private fun onShareClick() {
        if (isFinished || uiState.value.isLoading) return
        uiState.update { it.copy(isLoading = true) }

        modelScope.launch {
            opener.open(
                request = NativeSurveyOpener.Request(
                    surveyId = invite.surveyId,
                    source = AppRoute.NativeSurvey.Source.SHEET,
                    stage = invite.stage,
                    repeatAfterDays = invite.repeatAfterDays,
                    retryAfterCloseDays = invite.retryAfterCloseDays,
                ),
                router = router,
            )
            isFinished = true
            params.onDismiss()
        }
    }
}