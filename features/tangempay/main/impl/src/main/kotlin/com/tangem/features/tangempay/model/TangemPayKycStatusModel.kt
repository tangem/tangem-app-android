package com.tangem.features.tangempay.model

import androidx.compose.runtime.Stable
import androidx.compose.ui.text.style.TextDecoration
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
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
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_clock_28
import com.tangem.core.ui.res.generated.icons.ic_heart_broken_28
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.tangempay.component.TangemPayKycStatusComponent
import com.tangem.features.tangempay.component.TangemPayKycStatusComponent.Status
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Suppress("LongParameterList")
@Stable
@ModelScoped
internal class TangemPayKycStatusModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val onboardingRepository: OnboardingRepository,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val paySupportRouting: PaySupportRouting,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
) : Model() {

    private val params = paramsContainer.require<TangemPayKycStatusComponent.Params>()
    private val userWalletId = params.userWalletId

    val modal: StateFlow<MessageModalUM?>
        field = MutableStateFlow<MessageModalUM?>(
            when (val status = params.status) {
                Status.InProgress -> inProgressModal()
                is Status.Rejected -> rejectedModal(status.customerId)
            },
        )

    val paySupportSlotNavigation = SlotNavigation<PaySupportAddressComponent.Params>()

    private var isCancellationConfirming = false
    private var isPaySupportShown = false
    private var runningWorkCount = 0
    private var isClosed = false

    fun onModalDismiss() {
        modal.value = null
        closeIfIdle()
    }

    fun onPaySupportDismiss() {
        isPaySupportShown = false
        paySupportSlotNavigation.dismiss()
        closeIfIdle()
    }

    private fun inProgressModal() = messageModalUM {
        status {
            variant = TangemModalStatus.Variant.Info
            title = resourceReference(R.string.tangempay_kyc_in_progress)
            description = resourceReference(R.string.tangempay_kyc_in_progress_popup_description)
            glyph(Icons.ic_clock_28)
        }
        primaryButton {
            text = resourceReference(R.string.tangempay_kyc_in_progress_notification_button)
            onClick {
                params.callback.onContinueKycClick(userWalletId, IN_PROGRESS_SHEET_ORIGIN)
                dismiss()
            }
        }
        secondaryButton {
            text = resourceReference(R.string.tangempay_cancel_kyc)
            onClick {
                confirmKycCancellation()
                dismiss()
            }
        }
    }

    private fun rejectedModal(customerId: String) = messageModalUM {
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
                        params.callback.onContinueKycClick(userWalletId, REJECTED_SHEET_ORIGIN)
                        onModalDismiss()
                    },
                ),
            )
            glyph(Icons.ic_heart_broken_28)
        }
        primaryButton {
            text = resourceReference(R.string.tangempay_go_to_support)
            onClick {
                contactSupport(customerId)
                dismiss()
            }
        }
        secondaryButton {
            text = resourceReference(R.string.tangempay_kyc_rejected_button_text)
            onClick {
                disableTangemPay(REJECTED_SHEET_ORIGIN)
                dismiss()
            }
        }
    }

    private fun confirmKycCancellation() {
        isCancellationConfirming = true
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(R.string.tangempay_kyc_confirm_cancellation_alert_title),
                message = resourceReference(R.string.tangempay_kyc_confirm_cancellation_description),
                firstAction = EventMessageAction(
                    title = resourceReference(R.string.common_not_now),
                    onClick = {},
                ),
                secondAction = EventMessageAction(
                    title = resourceReference(R.string.common_confirm),
                    onClick = { disableTangemPay(IN_PROGRESS_SHEET_ORIGIN) },
                ),
                onDismissRequest = ::onCancellationConfirmationClosed,
            ),
        )
    }

    private fun onCancellationConfirmationClosed() {
        isCancellationConfirming = false
        closeIfIdle()
    }

    private fun contactSupport(customerId: String) {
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
        runPendingWork {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.KycRejected(
                    walletMetaInfo = WalletMetaInfo(userWalletId = userWalletId),
                    customerId = customerId,
                ),
                paySupportContext = context,
            ).onLeft { error ->
                context ?: return@onLeft
                isPaySupportShown = true
                paySupportSlotNavigation.activate(
                    PaySupportAddressComponent.Params(
                        address = error.address,
                        sourceId = context.source.id,
                        logsPath = error.attachment?.path,
                    ),
                )
            }
        }
    }

    private fun disableTangemPay(origin: KycOrigin) {
        analyticsEventHandler.send(
            TangemPayAnalyticsEvents.KycCancelled(source = origin.source, kycCase = origin.kycCase),
        )
        runPendingWork {
            onboardingRepository.disableTangemPay(userWalletId)
                .onRight { paymentAccountStatusFetcher.invoke(PaymentAccountStatusFetcher.Params(userWalletId)) }
                .onLeft { uiMessageSender.send(ToastMessage(resourceReference(R.string.common_something_went_wrong))) }
        }
    }

    private fun runPendingWork(block: suspend () -> Unit) {
        runningWorkCount++
        modelScope.launch {
            try {
                block()
            } finally {
                runningWorkCount--
                closeIfIdle()
            }
        }
    }

    private fun closeIfIdle() {
        val isBusy = modal.value != null || isCancellationConfirming || isPaySupportShown || runningWorkCount > 0
        if (isBusy || isClosed) return
        isClosed = true
        params.callback.onKycStatusClosed()
    }

    private companion object {
        val IN_PROGRESS_SHEET_ORIGIN = KycOrigin(source = KycSource.IN_PROGRESS_SHEET, kycCase = KycCase.ON_REVIEW)
        val REJECTED_SHEET_ORIGIN = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)
    }
}