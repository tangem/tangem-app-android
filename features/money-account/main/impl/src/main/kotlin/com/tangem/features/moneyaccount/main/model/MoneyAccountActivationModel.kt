package com.tangem.features.moneyaccount.main.model

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.analytics.MoneyAccountOfferAnalyticsSender
import com.tangem.domain.moneyaccount.model.IssueMoneyAccountError
import com.tangem.domain.moneyaccount.usecase.IssueMoneyAccountUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.moneyaccount.main.component.MoneyAccountActivationComponent
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountActivationUM
import com.tangem.features.tangempay.TangemPayConstants
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.tangem.features.moneyaccount.main.impl.R as ImplR

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class MoneyAccountActivationModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val issueMoneyAccountUseCase: IssueMoneyAccountUseCase,
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
    private val urlOpener: UrlOpener,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
    private val offerAnalyticsSender: MoneyAccountOfferAnalyticsSender,
) : Model() {

    private val params = paramsContainer.require<MoneyAccountActivationComponent.Params>()
    private val activationJobHolder = JobHolder()

    val uiState: StateFlow<MoneyAccountActivationUM>
        field = MutableStateFlow(
            MoneyAccountActivationUM(
                header = createHeader(),
                activateButtonText = createActivateButtonText(),
                isColdWallet = isColdWallet(),
                isActivationInProgress = false,
                onActivateClick = ::onActivateClick,
                onTermsClick = createTermsClick(),
                onDismiss = ::onDismiss,
            ),
        )

    init {
        if (params.currency == MoneyAccountCurrency.EUR) {
            modelScope.launch {
                offerAnalyticsSender.onOfferOpened(userWalletId = params.userWalletId, currency = params.currency)
            }
        }
    }

    fun onDismiss() {
        params.callback.onActivationDismiss()
    }

    private fun onActivateClick() {
        if (uiState.value.isActivationInProgress) return

        modelScope.launch {
            uiState.update { it.copy(isActivationInProgress = true) }
            issueMoneyAccountUseCase(userWalletId = params.userWalletId, currency = params.currency)
                .onRight {
                    params.callback.onActivationDismiss()
                    if (params.currency == MoneyAccountCurrency.USD) {
                        openUsdSuccessScreen()
                    }
                }
                .onLeft { error ->
                    uiState.update { it.copy(isActivationInProgress = false) }
                    if (error != IssueMoneyAccountError.UserCancelled) {
                        showErrorDialog()
                    }
                }
        }.saveIn(activationJobHolder)
    }

    private fun openUsdSuccessScreen() {
        val product = TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess.Product.MONEY_ACCOUNT_USD
        router.push(TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess(product = product))
    }

    private fun createTermsClick(): (() -> Unit)? = when (params.currency) {
        MoneyAccountCurrency.USD -> ::onTermsClick
        MoneyAccountCurrency.EUR -> null
    }

    private fun onTermsClick() {
        urlOpener.openUrl(TangemPayConstants.virtualAccountTermsLink())
    }

    private fun showErrorDialog() {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.common_something_went_wrong),
                message = resourceReference(R.string.common_try_again_later),
            ),
        )
    }

    private fun createHeader(): MoneyAccountActivationUM.HeaderUM = when (params.currency) {
        MoneyAccountCurrency.USD -> MoneyAccountActivationUM.HeaderUM(
            icon = if (moneyAccountFeatureToggles.isEurEnabled) {
                MoneyAccountActivationUM.IconUM.Flag(res = ImplR.drawable.img_flag_usa_40)
            } else {
                MoneyAccountActivationUM.IconUM.MoneyAvatar
            },
            title = resourceReference(R.string.money_account_main_name),
            description = resourceReference(R.string.money_account_main_status_dialog_not_started_description),
        )
        MoneyAccountCurrency.EUR -> MoneyAccountActivationUM.HeaderUM(
            icon = MoneyAccountActivationUM.IconUM.Flag(res = ImplR.drawable.img_flag_eu_40),
            title = resourceReference(R.string.money_account_eur_main_name),
            description = resourceReference(R.string.money_account_eur_main_status_dialog_not_started_description),
        )
    }

    private fun createActivateButtonText(): TextReference = when (params.currency) {
        MoneyAccountCurrency.USD -> resourceReference(R.string.common_activate)
        MoneyAccountCurrency.EUR -> resourceReference(R.string.common_get_started)
    }

    private fun isColdWallet(): Boolean {
        val userWallet = getUserWalletUseCase(params.userWalletId).getOrElse { return false }
        return userWallet is UserWallet.Cold
    }
}