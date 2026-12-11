package com.tangem.features.tangempay.eligibility.waitlist

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.tangempay.model.TangemPayWaitlistEntry
import com.tangem.domain.tangempay.usecase.JoinTangemPayWaitlistUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.eligibility.TangemPayWaitlistComponent
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.withCacheBypass
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class TangemPayWaitlistModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
    private val urlOpener: UrlOpener,
    private val joinWaitlistUseCase: JoinTangemPayWaitlistUseCase,
    private val analytics: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<TangemPayWaitlistComponent.Params>()
    private val idempotencyKey = UUID.randomUUID().toString()

    val uiState: StateFlow<TangemPayWaitlistUM>
        field = MutableStateFlow(getInitialState())

    init {
        analytics.send(TangemPayAnalyticsEvents.Eligibility.WaitlistScreenOpened())
    }

    fun dismiss() {
        params.onDismiss()
    }

    private fun onEmailChange(email: String) {
        uiState.update { state ->
            if (state.isSaveInProgress) return@update state
            state.copy(
                email = email,
                emailError = null,
                isSaveEnabled = email.isNotBlank(),
            )
        }
    }

    private fun onEmailClearClick() {
        uiState.update { state ->
            if (state.isSaveInProgress) return@update state
            state.copy(email = "", emailError = null, isSaveEnabled = false)
        }
    }

    private fun onMarketingConsentClick() {
        uiState.update { state ->
            if (state.isSaveInProgress) return@update state
            state.copy(isMarketingConsentGiven = !state.isMarketingConsentGiven)
        }
    }

    private fun onPrivacyPolicyClick() {
        urlOpener.openUrl(PRIVACY_POLICY_URL.withCacheBypass())
    }

    private fun onSaveClick() {
        val state = uiState.value
        if (state.isSaveInProgress) return

        val email = state.email.trim()
        if (!isEmailValid(email)) {
            uiState.update { it.copy(emailError = resourceReference(R.string.common_error_email_incorrect_format)) }
            return
        }

        uiState.update { it.copy(isSaveInProgress = true, isSaveEnabled = false, emailError = null) }

        modelScope.launch {
            joinWaitlistUseCase(
                userWalletId = params.userWalletId,
                products = params.products,
                entry = TangemPayWaitlistEntry(
                    email = email,
                    countryCode = params.countryCode,
                    regionCode = params.regionCode,
                    isMarketingConsentGiven = state.isMarketingConsentGiven,
                ),
                idempotencyKey = idempotencyKey,
            )
                .onRight { onJoined() }
                .onLeft(::onJoinFailed)
        }
    }

    private fun onJoined() {
        analytics.send(TangemPayAnalyticsEvents.Eligibility.WaitlistSaved())
        dismiss()
        uiMessageSender.send(
            SnackbarMessage(message = resourceReference(R.string.tangempay_waitlist_joined_message)),
        )
        params.onJoined?.invoke() ?: router.replaceAll(WalletFeatureEntry)
    }

    private fun onJoinFailed(error: TangemPayApiError) {
        uiState.update { state ->
            state.copy(
                isSaveInProgress = false,
                isSaveEnabled = state.email.isNotBlank(),
            )
        }
        when (error) {
            is TangemPayApiError.WaitlistInvalidEmail -> {
                uiState.update { state ->
                    state.copy(
                        emailError = resourceReference(R.string.common_error_email_incorrect_format),
                    )
                }
            }
            else -> uiMessageSender.send(
                DialogMessage(
                    title = resourceReference(R.string.common_something_went_wrong),
                    message = resourceReference(R.string.common_try_again_later),
                ),
            )
        }
    }

    private fun isEmailValid(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

    private fun getInitialState(): TangemPayWaitlistUM {
        return TangemPayWaitlistUM(
            email = "",
            emailError = null,
            isMarketingConsentGiven = false,
            isSaveEnabled = false,
            isSaveInProgress = false,
            onEmailChange = ::onEmailChange,
            onEmailClearClick = ::onEmailClearClick,
            onMarketingConsentClick = ::onMarketingConsentClick,
            onPrivacyPolicyClick = ::onPrivacyPolicyClick,
            onSaveClick = ::onSaveClick,
            onDismiss = ::dismiss,
        )
    }

    private companion object {
        const val PRIVACY_POLICY_URL = "https://tangem.com/docs/en/privacy-policy.pdf"
        val EMAIL_REGEX = "[^@\\s]+@[^@\\s.]+\\.[^@\\s]{2,}".toRegex()
    }
}