package com.tangem.features.tangempay.model

import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent.SellVerification
import com.tangem.features.kyc.KycFeatureEntry
import androidx.compose.runtime.Stable
import androidx.compose.ui.text.style.TextDecoration
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.R
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.styledResourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.ToastMessage
import com.tangem.core.ui.message.modal.MessageModalUM
import com.tangem.core.ui.message.modal.messageModalUM
import com.tangem.core.ui.message.modalMessage
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_clock_28
import com.tangem.core.ui.res.generated.icons.ic_heart_broken_28
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.account.status.utils.MainExpandedAccountsHolder
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.moneyaccount.main.component.MoneyAccountRowComponent
import com.tangem.features.tangempay.component.TangemPayAccountsBlockComponent
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.features.tangempay.entity.TangemPayMainUM
import com.tangem.features.tangempay.model.converter.TangemPayGroupConverter
import com.tangem.features.tangempay.model.converter.TangemPayMainBlockConverter
import com.tangem.features.tangempay.model.converter.TangemPayMainBlockIntents
import com.tangem.features.tangempay.ui.state.TangemPayAccountsBlockUM
import com.tangem.features.tangempay.ui.state.TangemPayGroupUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Suppress("LongParameterList", "TooManyFunctions")
@Stable
@ModelScoped
internal class TangemPayAccountsBlockModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
    private val expandedAccountsHolder: MainExpandedAccountsHolder,
    private val onboardingRepository: OnboardingRepository,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val paySupportRouting: PaySupportRouting,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
) : Model(),
    TangemPayMainBlockIntents,
    MoneyAccountRowComponent.ModelCallback {

    private val params = paramsContainer.require<TangemPayAccountsBlockComponent.Params>()
    private val states = mutableMapOf<UserWalletId, StateFlow<TangemPayAccountsBlockUM>>()

    val kycRejectedModal: StateFlow<MessageModalUM?>
        field = MutableStateFlow(null)

    val paySupportSlotNavigation = SlotNavigation<PaySupportAddressComponent.Params>()

    init {
        params.sellVerificationRequests?.onEach { request ->
            when (request) {
                is SellVerification.Pending -> onKycProgressClicked(request.userWalletId)
                is SellVerification.Rejected -> onKycRejectedClicked(request.userWalletId, request.customerId)
            }
        }?.launchIn(modelScope)
    }

    fun state(userWalletId: UserWalletId): StateFlow<TangemPayAccountsBlockUM> = states.getOrPut(userWalletId) {
        combine(
            flow = singleAccountStatusListSupplier(userWalletId)
                .map { accountList ->
                    val statuses = accountList.accountStatuses
                    statuses.filterIsInstance<AccountStatus.Payment>().firstOrNull() to
                        statuses.filterIsInstance<AccountStatus.Money>().firstOrNull()
                }
                .distinctUntilChanged(),
            flow2 = expandedAccountsHolder.expandedAccounts(userWalletId),
            transform = ::Pair,
        )
            .scan(EMPTY_STATE) { prevState, (accountStatuses, expandedAccounts) ->
                val (paymentStatus, moneyStatus) = accountStatuses
                val payment = paymentStatus?.let(TangemPayMainBlockConverter(tangemPayClickIntents = this)::convert)
                    ?: prevState.payment
                TangemPayAccountsBlockUM(
                    group = groupState(
                        paymentStatus = paymentStatus,
                        moneyStatus = moneyStatus,
                        payment = payment,
                        expandedAccounts = expandedAccounts,
                    ),
                    payment = payment,
                )
            }
            .stateIn(
                scope = modelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = EMPTY_STATE,
            )
    }

    override fun openDetails(status: AccountStatus.Payment) {
        params.callback.onPaymentAccountOpened(userWalletId = status.account.userWalletId)
        router.push(TangemPayDetailsFeatureEntry(status = status))
    }

    override fun onKycProgressClicked(userWalletId: UserWalletId) {
        val cancelKycConfirmDialogMessage = DialogMessage(
            title = resourceReference(R.string.tangempay_kyc_confirm_cancellation_alert_title),
            message = resourceReference(R.string.tangempay_kyc_confirm_cancellation_description),
            firstAction = EventMessageAction(
                title = resourceReference(R.string.common_not_now),
                onClick = {},
            ),
            secondAction = EventMessageAction(
                title = resourceReference(R.string.common_confirm),
                onClick = { disableTangemPay(userWalletId, IN_PROGRESS_SHEET_ORIGIN) },
            ),
        )
        val kycInfoModal = modalMessage {
            status {
                variant = TangemModalStatus.Variant.Info
                title = resourceReference(R.string.tangempay_kyc_in_progress)
                description = resourceReference(R.string.tangempay_kyc_in_progress_popup_description)
                glyph(Icons.ic_clock_28)
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_kyc_in_progress_notification_button)
                onClick {
                    openOnboarding(userWalletId = userWalletId, kycOrigin = IN_PROGRESS_SHEET_ORIGIN)
                    dismiss()
                }
            }
            secondaryButton {
                text = resourceReference(R.string.tangempay_cancel_kyc)
                onClick {
                    uiMessageSender.send(cancelKycConfirmDialogMessage)
                    dismiss()
                }
            }
        }

        uiMessageSender.send(kycInfoModal)
    }

    override fun onKycRequiredClicked(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency?,
    ) {
        if (customerResidency == null) {
            openEligibility(userWalletId)
        } else {
            showRegionUnavailableBottomSheet(userWalletId, customerId, customerResidency)
        }
    }

    override fun onVerifiedClicked(userWalletId: UserWalletId) {
        router.push(TangemPayOnboardingFeatureEntry.TangemPayVerified(userWalletId = userWalletId))
    }

    override fun onKycRejectedClicked(userWalletId: UserWalletId, customerId: String) {
        kycRejectedModal.value = messageModalUM {
            status {
                variant = TangemModalStatus.Variant.Error
                title = resourceReference(R.string.tangempay_kyc_rejected)
                description = combinedReference(
                    resourceReference(R.string.tangempay_kyc_rejected_description),
                    stringReference(" "),
                    styledResourceReference(
                        id = R.string.tangempay_kyc_rejected_description_span,
                        spanStyleReference = {
                            TangemTheme.typography.body2.copy(TangemTheme.colors3.text.accent.blue).toSpanStyle()
                                .copy(textDecoration = TextDecoration.None)
                        },
                        onClick = {
                            openOnboarding(userWalletId = userWalletId, kycOrigin = REJECTED_SHEET_ORIGIN)
                            onKycRejectedDismiss()
                        },
                    ),
                )
                glyph(Icons.ic_heart_broken_28)
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_go_to_support)
                onClick {
                    onClickGoToSupport(userWalletId = userWalletId, customerId = customerId)
                    dismiss()
                }
            }
            secondaryButton {
                text = resourceReference(R.string.tangempay_kyc_rejected_button_text)
                onClick {
                    disableTangemPay(userWalletId, REJECTED_SHEET_ORIGIN)
                    dismiss()
                }
            }
        }
        params.callback.onBottomSheetShown()
    }

    fun onKycRejectedDismiss() {
        kycRejectedModal.value = null
    }

    override fun onGroupClick(accountId: AccountId, isExpanded: Boolean) {
        if (isExpanded) {
            expandedAccountsHolder.collapseAccount(accountId)
        } else {
            expandedAccountsHolder.expandAccount(accountId)
            params.callback.onGroupExpanded()
        }
    }

    private fun onClickGoToSupport(userWalletId: UserWalletId, customerId: String) {
        val context = paySupportRouting.context(source = PaySupportSource.KYC_REJECTED_POPUP, customerId = customerId)
        analyticsEventHandler.send(
            context?.toRequestSupportEvent() ?: Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay),
        )
        analyticsEventHandler.send(
            TangemPayAnalyticsEvents.KycContactSupportClicked(
                source = KycSource.REJECTED_SHEET,
                kycCase = KycCase.DECLINED,
            ),
        )
        modelScope.launch {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.KycRejected(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = customerId,
                ),
                paySupportContext = context,
            ).onLeft { error -> context?.let { openPaySupportAddress(error = error, sourceId = it.source.id) } }
        }
    }

    private fun openPaySupportAddress(error: NoMailAppError, sourceId: String) {
        paySupportSlotNavigation.activate(
            PaySupportAddressComponent.Params(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    override fun onMoneyAccountOpened(userWalletId: UserWalletId) {
        params.callback.onMoneyAccountOpened(userWalletId = userWalletId)
    }

    override fun onBottomSheetShown() {
        params.callback.onBottomSheetShown()
    }

    private fun groupState(
        paymentStatus: AccountStatus.Payment?,
        moneyStatus: AccountStatus.Money?,
        payment: TangemPayMainUM,
        expandedAccounts: Set<AccountId>,
    ): TangemPayGroupUM {
        return TangemPayGroupConverter(expandedAccounts = expandedAccounts, intents = this).convert(
            paymentStatus = paymentStatus,
            moneyStatus = moneyStatus,
            tangemPayMainUM = payment,
        )
    }

    private fun openOnboarding(userWalletId: UserWalletId, kycOrigin: KycOrigin) {
        if (params.sellVerificationRequests != null) {
            router.push(KycFeatureEntry(userWalletId, kycOrigin))
            return
        }
        router.push(
            TangemPayOnboardingFeatureEntry.TangemPayOnboarding(
                mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.ContinueOnboarding(
                    userWalletId = userWalletId,
                    kycOrigin = kycOrigin,
                ),
            ),
        )
    }

    private fun openEligibility(userWalletId: UserWalletId) {
        router.push(TangemPayEligibilityFeatureEntry(userWalletId = userWalletId))
    }

    private fun showRegionUnavailableBottomSheet(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency,
    ) {
        val bottomSheet = regionUnavailableBottomSheet(
            onContactSupportClick = {
                contactSupportForRegionUnavailable(userWalletId, customerId, customerResidency)
            },
            secondaryAction = EventMessageAction(
                title = resourceReference(R.string.tangempay_region_unavailable_secondary_button),
                onClick = { openEligibility(userWalletId) },
            ),
            onHideAccountClick = { disableTangemPay(userWalletId, REGION_UNAVAILABLE_ROW_ORIGIN) },
        )

        uiMessageSender.send(bottomSheet)
    }

    private fun contactSupportForRegionUnavailable(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency,
    ) {
        val context = paySupportRouting.context(
            source = PaySupportSource.REGION_UNAVAILABLE_POPUP,
            customerId = customerId,
            residency = customerResidency,
        )
        if (context != null) analyticsEventHandler.send(context.toRequestSupportEvent())
        modelScope.launch {
            sendFeedbackEmailUseCase(
                type = kycRequiredFeedbackEmailType(userWalletId, customerId),
                paySupportContext = context,
            ).onLeft { error -> context?.let { openPaySupportAddress(error = error, sourceId = it.source.id) } }
        }
    }

    private fun disableTangemPay(userWalletId: UserWalletId, origin: KycOrigin) {
        analyticsEventHandler.send(
            TangemPayAnalyticsEvents.KycCancelled(source = origin.source, kycCase = origin.kycCase),
        )
        modelScope.launch {
            onboardingRepository.disableTangemPay(userWalletId)
                .onRight {
                    paymentAccountStatusFetcher.invoke(PaymentAccountStatusFetcher.Params(userWalletId))
                }
                .onLeft { uiMessageSender.send(ToastMessage(resourceReference(R.string.common_something_went_wrong))) }
        }
    }

    private fun kycRequiredFeedbackEmailType(userWalletId: UserWalletId, customerId: String?): FeedbackEmailType {
        val walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId)
        return if (customerId != null) {
            FeedbackEmailType.TangemPay.DirectUserRequest(walletMetaInfo = walletMetaInfo, customerId = customerId)
        } else {
            FeedbackEmailType.DirectUserRequest(walletMetaInfo = walletMetaInfo)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L

        val EMPTY_STATE = TangemPayAccountsBlockUM(group = TangemPayGroupUM.Hidden, payment = TangemPayMainUM.Empty)
        val IN_PROGRESS_SHEET_ORIGIN = KycOrigin(source = KycSource.IN_PROGRESS_SHEET, kycCase = KycCase.ON_REVIEW)
        val REJECTED_SHEET_ORIGIN = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)
        val REGION_UNAVAILABLE_ROW_ORIGIN = KycOrigin(source = KycSource.ROW, kycCase = KycCase.REGION_UNAVAILABLE)
    }
}