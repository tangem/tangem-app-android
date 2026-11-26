package com.tangem.features.moneyaccount.main.model

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.R
import com.tangem.core.ui.components.bottomsheets.message.*
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.bottomSheetMessage
import com.tangem.core.ui.message.modalMessage
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_clock_28
import com.tangem.core.ui.res.generated.icons.ic_heart_broken_28
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.main.component.MoneyAccountActivationComponent
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.moneyaccount.main.model.converter.MoneyAccountMainBlockConverter
import com.tangem.features.moneyaccount.main.model.converter.MoneyAccountMainBlockIntents
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class MoneyAccountRowModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
    private val uiMessageSender: UiMessageSender,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
) : Model(), MoneyAccountMainBlockIntents, MoneyAccountActivationComponent.ModelCallback {

    private val params = paramsContainer.require<MoneyAccountRowComponent.Params>()
    private val states = mutableMapOf<UserWalletId, StateFlow<MoneyAccountMainUM>>()

    val bottomSheetNavigation = SlotNavigation<MoneyAccountRowSheetConfig>()

    fun state(userWalletId: UserWalletId): StateFlow<MoneyAccountMainUM> = states.getOrPut(userWalletId) {
        singleAccountStatusListSupplier(userWalletId)
            .map { accountList -> accountList.accountStatuses.filterIsInstance<AccountStatus.Money>().firstOrNull() }
            .filterNotNull()
            .distinctUntilChanged()
            .map { status ->
                MoneyAccountMainBlockConverter(
                    moneyAccountIntents = this,
                    isYieldModeEnabled = moneyAccountFeatureToggles.isYieldModeEnabled,
                ).convert(status)
            }
            .stateIn(
                scope = modelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = MoneyAccountMainUM.Empty,
            )
    }

    override fun onMoneyAccountNotStartedClicked(userWalletId: UserWalletId) {
        bottomSheetNavigation.activate(MoneyAccountRowSheetConfig.Activation(userWalletId = userWalletId))
    }

    override fun onMoneyAccountActivatingClicked() {
        val bottomSheet = bottomSheetMessage {
            infoBlock {
                vector(Icons.ic_clock_28) {
                    type = MessageBottomSheetUM.Vector.Type.Informative
                    backgroundType = MessageBottomSheetUM.Vector.BackgroundType.Informative
                }
                title = resourceReference(R.string.money_account_main_status_dialog_activating_title)
                body = resourceReference(R.string.money_account_main_status_dialog_activating_description)
            }
            secondaryButton {
                text = resourceReference(R.string.common_got_it)
                onClick { closeBs() }
            }
        }

        uiMessageSender.send(bottomSheet)
    }

    override fun onMoneyAccountFailedClicked(userWalletId: UserWalletId, customerId: String) {
        val modal = modalMessage {
            status {
                variant = TangemModalStatus.Variant.Error
                title = resourceReference(R.string.money_account_main_status_dialog_failed_title)
                description = resourceReference(R.string.money_account_main_status_dialog_failed_description)
                glyph(Icons.ic_heart_broken_28)
            }
            primaryButton {
                text = resourceReference(R.string.common_contact_support)
                onClick {
                    contactSupport(userWalletId = userWalletId, customerId = customerId)
                    dismiss()
                }
            }
        }

        uiMessageSender.send(modal)
    }

    override fun onMoneyAccountClicked(userWalletId: UserWalletId) {
        params.callback.onMoneyAccountOpened(userWalletId = userWalletId)
        router.push(MoneyAccountDetailsFeatureEntry(userWalletId = userWalletId))
    }

    fun onBottomSheetShown() {
        params.callback.onBottomSheetShown()
    }

    override fun onActivationDismiss() {
        bottomSheetNavigation.dismiss()
    }

    private fun contactSupport(userWalletId: UserWalletId, customerId: String) {
        analyticsEventHandler.send(Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay))
        modelScope.launch {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.MoneyAccountRequest(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = customerId,
                ),
            )
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}