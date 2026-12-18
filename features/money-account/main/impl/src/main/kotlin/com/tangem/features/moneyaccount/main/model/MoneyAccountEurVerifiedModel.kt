package com.tangem.features.moneyaccount.main.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_24
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.isColdWallet
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.model.AccountIssueWalletSignResult
import com.tangem.domain.moneyaccount.usecase.SignAccountIssueWalletMessageUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.moneyaccount.main.component.MoneyAccountEurVerifiedFeatureEntry
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountEurVerifiedUM
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class MoneyAccountEurVerifiedModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    getUserWalletUseCase: GetUserWalletUseCase,
    analyticsEventHandler: AnalyticsEventHandler,
    private val signAccountIssueWalletMessageUseCase: SignAccountIssueWalletMessageUseCase,
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
) : Model() {

    private val entry = paramsContainer.require<MoneyAccountEurVerifiedFeatureEntry>()
    private val idempotencyKey = UUID.randomUUID().toString()
    private val activationJobHolder = JobHolder()

    val uiState: StateFlow<MoneyAccountEurVerifiedUM>
        field = MutableStateFlow(
            MoneyAccountEurVerifiedUM(
                activateIconEnd = TangemIconUM.Icon(imageVector = Icons.ic_logo_tangem_24)
                    .takeIf { getUserWalletUseCase(entry.userWalletId).getOrNull()?.isColdWallet == true },
                isActivationInProgress = false,
                onActivateClick = ::onActivateClick,
                onCloseClick = ::onCloseClick,
            ),
        )

    init {
        analyticsEventHandler.send(MoneyAccountAnalyticsEvents.AccountVerifiedScreenOpened(MoneyAccountCurrency.EUR))
    }

    private fun onActivateClick() {
        if (uiState.value.isActivationInProgress) return

        modelScope.launch {
            uiState.update { it.copy(isActivationInProgress = true) }
            signAccountIssueWalletMessageUseCase(
                userWalletId = entry.userWalletId,
                orderId = entry.orderId,
                idempotencyKey = idempotencyKey,
            )
                .onRight { result ->
                    when (result) {
                        AccountIssueWalletSignResult.Signed -> {
                            val product =
                                TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess.Product.MONEY_ACCOUNT_EUR
                            router.replaceCurrent(TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess(product))
                        }
                        AccountIssueWalletSignResult.Cancelled -> {
                            uiState.update { it.copy(isActivationInProgress = false) }
                        }
                    }
                }
                .onLeft {
                    uiState.update { state -> state.copy(isActivationInProgress = false) }
                    showErrorDialog()
                }
        }.saveIn(activationJobHolder)
    }

    private fun showErrorDialog() {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_try_again_later),
            ),
        )
    }

    private fun onCloseClick() {
        router.pop()
    }
}