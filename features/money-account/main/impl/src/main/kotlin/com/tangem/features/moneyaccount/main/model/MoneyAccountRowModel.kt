package com.tangem.features.moneyaccount.main.model

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.modalMessage
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_clock_28
import com.tangem.core.ui.res.generated.icons.ic_heart_broken_28
import com.tangem.core.ui.res.generated.icons.ic_lightning_28
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.account.fiatCurrencyCode
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.ActionRequiredKind
import com.tangem.domain.moneyaccount.usecase.CompleteMoneyAccountVerificationUseCase
import com.tangem.features.kyc.KycFeatureEntry
import com.tangem.features.moneyaccount.details.component.MoneyAccountDetailsFeatureEntry
import com.tangem.features.moneyaccount.main.component.MoneyAccountActivationComponent
import com.tangem.features.moneyaccount.main.component.MoneyAccountEurVerifiedFeatureEntry
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.moneyaccount.main.component.MoneyAccountTermsComponent
import com.tangem.features.moneyaccount.main.entity.MoneyAccountMainUM
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountCurrencyRowUM
import com.tangem.features.moneyaccount.main.model.converter.MoneyAccountCurrencyAppearanceConverter
import com.tangem.features.moneyaccount.main.model.converter.MoneyAccountMainBlockConverter
import com.tangem.features.moneyaccount.main.model.converter.MoneyAccountMainBlockIntents
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    private val paySupportRouting: PaySupportRouting,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
    private val urlOpener: UrlOpener,
    private val completeMoneyAccountVerificationUseCase: CompleteMoneyAccountVerificationUseCase,
) : Model(),
    MoneyAccountMainBlockIntents,
    MoneyAccountActivationComponent.ModelCallback,
    MoneyAccountTermsComponent.ModelCallback {

    private val params = paramsContainer.require<MoneyAccountRowComponent.Params>()
    private val states = mutableMapOf<UserWalletId, StateFlow<MoneyAccountMainUM>>()
    private val currencyRowStates = mutableMapOf<UserWalletId, StateFlow<MoneyAccountCurrencyRowUM>>()
    private val appearance = MoneyAccountCurrencyAppearanceConverter().convert(params.currency)
    private val completeVerificationJobHolder = JobHolder()

    val bottomSheetNavigation = SlotNavigation<MoneyAccountRowSheetConfig>()

    val isCurrencyRowEnabled: Boolean
        get() = moneyAccountFeatureToggles.isEurEnabled

    fun state(userWalletId: UserWalletId): StateFlow<MoneyAccountMainUM> = states.getOrPut(userWalletId) {
        singleAccountStatusListSupplier(userWalletId)
            .mapNotNull { accountList ->
                accountList.accountStatuses.filterIsInstance<AccountStatus.Money>()
                    .firstOrNull { it.account.currency == params.currency }
            }
            .distinctUntilChanged()
            .map { status -> MoneyAccountMainBlockConverter(moneyAccountIntents = this).convert(status) }
            .stateIn(
                scope = modelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = MoneyAccountMainUM.Empty,
            )
    }

    fun currencyRowState(userWalletId: UserWalletId): StateFlow<MoneyAccountCurrencyRowUM> =
        currencyRowStates.getOrPut(userWalletId) {
            state(userWalletId)
                .map { state -> MoneyAccountCurrencyRowUM(appearance = appearance, state = state) }
                .stateIn(
                    scope = modelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = MoneyAccountCurrencyRowUM(appearance = appearance, state = MoneyAccountMainUM.Empty),
                )
        }

    override fun onMoneyAccountNotStartedClicked(userWalletId: UserWalletId) {
        bottomSheetNavigation.activate(MoneyAccountRowSheetConfig.Activation(userWalletId = userWalletId))
    }

    override fun onMoneyAccountActivatingClicked() {
        val modal = modalMessage {
            status {
                variant = TangemModalStatus.Variant.Info
                title = resourceReference(
                    id = R.string.money_account_main_status_dialog_activating_title_v2,
                    formatArgs = wrappedList(params.currency.fiatCurrencyCode),
                )
                description = resourceReference(R.string.money_account_main_status_dialog_activating_description)
                glyph(Icons.ic_clock_28)
            }
            secondaryButton {
                text = resourceReference(R.string.common_got_it)
            }
        }

        uiMessageSender.send(modal)
    }

    override fun onMoneyAccountVerificationClicked() {
        val modal = modalMessage {
            status {
                variant = TangemModalStatus.Variant.Info
                title = resourceReference(R.string.money_account_main_status_dialog_verification_title)
                description = resourceReference(R.string.money_account_main_status_dialog_verification_description)
                glyph(Icons.ic_clock_28)
            }
            secondaryButton {
                text = resourceReference(R.string.common_got_it)
            }
        }

        uiMessageSender.send(modal)
    }

    override fun onMoneyAccountCompleteVerificationClicked(
        userWalletId: UserWalletId,
        orderId: String,
        verificationUrl: String,
    ) {
        showActionRequiredModal(
            kind = ActionRequiredKind.INFORMATION,
            onProvideInformationClick = {
                completeVerification(userWalletId = userWalletId, orderId = orderId, verificationUrl = verificationUrl)
            },
        )
    }

    private fun completeVerification(userWalletId: UserWalletId, orderId: String, verificationUrl: String) {
        if (completeVerificationJobHolder.isActive) return

        modelScope.launch {
            completeMoneyAccountVerificationUseCase(userWalletId = userWalletId, orderId = orderId)
            urlOpener.openUrl(verificationUrl)
        }.saveIn(completeVerificationJobHolder)
    }

    override fun onMoneyAccountCompleteAdditionalKycClicked(userWalletId: UserWalletId) {
        showActionRequiredModal(
            kind = ActionRequiredKind.ADDRESS_PROOF,
            onProvideInformationClick = {
                router.push(
                    KycFeatureEntry(
                        userWalletId = userWalletId,
                        origin = KycOrigin(source = KycSource.ADDITIONAL_INFO, kycCase = null),
                    ),
                )
            },
        )
    }

    private fun showActionRequiredModal(kind: ActionRequiredKind, onProvideInformationClick: () -> Unit) {
        if (!moneyAccountFeatureToggles.isEurEnabled) {
            onMoneyAccountActivatingClicked()
            return
        }

        if (params.currency == MoneyAccountCurrency.EUR) {
            analyticsEventHandler.send(
                MoneyAccountAnalyticsEvents.AccountActionRequiredShown(currency = params.currency, kind = kind),
            )
        }

        val modal = modalMessage {
            status {
                variant = TangemModalStatus.Variant.Warning
                title = resourceReference(R.string.money_account_main_status_dialog_action_required_title)
                description = resourceReference(R.string.money_account_main_status_dialog_action_required_description)
                glyph(Icons.ic_lightning_28)
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_kyc_additional_info_button)
                onClick {
                    onProvideInformationClick()
                    dismiss()
                }
            }
        }

        uiMessageSender.send(modal)
    }

    override fun onMoneyAccountAcceptTermsClicked(
        userWalletId: UserWalletId,
        orderId: String,
        termsDocuments: List<TermsDocument>,
    ) {
        if (!moneyAccountFeatureToggles.isEurEnabled) {
            onMoneyAccountActivatingClicked()
            return
        }

        bottomSheetNavigation.activate(
            MoneyAccountRowSheetConfig.AcceptTerms(
                userWalletId = userWalletId,
                orderId = orderId,
                termsDocuments = termsDocuments,
            ),
        )
    }

    override fun onMoneyAccountSignWalletMessageClicked(userWalletId: UserWalletId, orderId: String) {
        if (!moneyAccountFeatureToggles.isEurEnabled) {
            onMoneyAccountActivatingClicked()
            return
        }

        router.push(MoneyAccountEurVerifiedFeatureEntry(userWalletId = userWalletId, orderId = orderId))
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
        router.push(MoneyAccountDetailsFeatureEntry(userWalletId = userWalletId, currency = params.currency))
    }

    fun onBottomSheetShown() {
        params.callback.onBottomSheetShown()
    }

    override fun onActivationDismiss() {
        bottomSheetNavigation.dismiss()
    }

    override fun onTermsDismiss() {
        bottomSheetNavigation.dismiss()
    }

    private fun contactSupport(userWalletId: UserWalletId, customerId: String) {
        val context = paySupportRouting.context(
            source = PaySupportSource.MONEY_ACCOUNT_FAILED,
            customerId = customerId,
            moneyAccountCurrency = params.currency,
        )
        analyticsEventHandler.send(context.toRequestSupportEvent())
        modelScope.launch {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.MoneyAccountRequest(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = customerId,
                    currency = params.currency,
                ),
                paySupportContext = context,
            ).onLeft { error -> openPaySupportAddress(error = error, sourceId = context.source.id) }
        }
    }

    private fun openPaySupportAddress(error: NoMailAppError, sourceId: String) {
        bottomSheetNavigation.activate(
            MoneyAccountRowSheetConfig.PaySupportAddress(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}