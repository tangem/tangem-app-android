package com.tangem.features.moneyaccount.main.model

import androidx.compose.runtime.Stable
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.usecase.AcceptMoneyAccountTermsUseCase
import com.tangem.features.moneyaccount.main.component.MoneyAccountTermsComponent
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountTermsUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
internal class MoneyAccountTermsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val urlOpener: UrlOpener,
    private val acceptMoneyAccountTermsUseCase: AcceptMoneyAccountTermsUseCase,
    private val uiMessageSender: UiMessageSender,
    analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    private val params = paramsContainer.require<MoneyAccountTermsComponent.Params>()
    private val acceptJobHolder = JobHolder()

    val uiState: StateFlow<MoneyAccountTermsUM>
        field = MutableStateFlow(
            MoneyAccountTermsUM(
                termsDocuments = params.termsDocuments.map { document ->
                    MoneyAccountTermsUM.TermsDocumentUM(
                        id = document.id,
                        name = document.displayName,
                        onClick = { urlOpener.openUrl(document.url) },
                    )
                }.toImmutableList(),
                isAgreeInProgress = false,
                onProviderClick = { urlOpener.openUrl(PROVIDER_SITE_URL) },
                onAgreeClick = ::onAgreeClick,
                onDismiss = ::onDismiss,
            ),
        )

    init {
        analyticsEventHandler.send(MoneyAccountAnalyticsEvents.AccountTermsScreenOpened(MoneyAccountCurrency.EUR))
    }

    fun onDismiss() {
        params.callback.onTermsDismiss()
    }

    private fun onAgreeClick() {
        if (uiState.value.isAgreeInProgress) return

        uiState.update { it.copy(isAgreeInProgress = true) }
        modelScope.launch {
            acceptMoneyAccountTermsUseCase(
                userWalletId = params.userWalletId,
                orderId = params.orderId,
                documentIds = params.termsDocuments.map { it.id },
            )
                .onRight { params.callback.onTermsDismiss() }
                .onLeft {
                    uiState.update { state -> state.copy(isAgreeInProgress = false) }
                    showErrorDialog()
                }
        }.saveIn(acceptJobHolder)
    }

    private fun showErrorDialog() {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_try_again_later),
            ),
        )
    }

    private companion object {
        const val PROVIDER_SITE_URL = "https://www.moonpay.com"
    }
}