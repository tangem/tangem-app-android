package com.tangem.feature.wallet.child.wallet.model.intents

import com.arkivanov.decompose.router.slot.activate
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.message.*
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.ToastMessage
import com.tangem.core.ui.message.bottomSheetMessage
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.kyc.KycCase
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.usecase.RenewTangemPaySessionUseCase
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.AccountType
import com.tangem.feature.wallet.presentation.wallet.analytics.utils.WalletTangemPayAnalyticsEventSender
import com.tangem.feature.wallet.presentation.wallet.state.WalletStateController
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletDialogConfig
import com.tangem.feature.wallet.presentation.wallet.state.transformers.TangemPayHideOnboardingStateTransformer
import com.tangem.feature.wallet.presentation.wallet.state.transformers.TangemPayRefreshShowProgressTransformer
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import kotlinx.coroutines.launch
import javax.inject.Inject

internal interface TangemPayIntents {

    fun onRefreshPayToken(userWallet: UserWallet)

    fun openDetails(status: AccountStatus.Payment)

    fun onKycProgressClicked(userWalletId: UserWalletId)

    fun onKycRequiredClicked(
        userWalletId: UserWalletId,
        customerId: String?,
        customerResidency: TangemPayCustomerResidency?,
    )

    fun onVerifiedClicked(userWalletId: UserWalletId)

    fun onKycRejectedClicked(userWalletId: UserWalletId, customerId: String)

    fun onKycRejectedOpenProfileClicked(userWalletId: UserWalletId)

    fun onKycRejectedGoToSupportClicked(customerId: String)

    fun onKycRejectedHideKycClicked(userWalletId: UserWalletId)

    fun onOnboardingBannerClick(userWalletId: UserWalletId)

    fun onOnboardingBannerCloseClick(userWalletId: UserWalletId)
}

@Suppress("LongParameterList")
@ModelScoped
internal class TangemPayClickIntentsImplementor @Inject constructor(
    private val stateHolder: WalletStateController,
    private val onboardingRepository: OnboardingRepository,
    private val renewTangemPaySessionUseCase: RenewTangemPaySessionUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val tangemPayOnboardingRepository: OnboardingRepository,
    private val uiMessageSender: UiMessageSender,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val tangemPayAnalyticsEventSender: WalletTangemPayAnalyticsEventSender,
    private val paySupportRouting: PaySupportRouting,
) : BaseWalletClickIntents(), TangemPayIntents {

    override fun onRefreshPayToken(userWallet: UserWallet) {
        stateHolder.update(
            TangemPayRefreshShowProgressTransformer(
                userWalletId = userWallet.walletId,
                shouldShowProgress = true,
            ),
        )

        modelScope.launch {
            renewTangemPaySessionUseCase(userWallet.walletId)
                .onLeft {
                    stateHolder.update(
                        TangemPayRefreshShowProgressTransformer(
                            userWalletId = userWallet.walletId,
                            shouldShowProgress = false,
                        ),
                    )
                }
        }
    }

    override fun openDetails(status: AccountStatus.Payment) {
        tangemPayAnalyticsEventSender.onAccountOpened(
            userWalletId = status.account.userWalletId,
            accountType = AccountType.PAYMENT,
        )
        router.openTangemPayDetails(status = status)
    }

    override fun onKycProgressClicked(userWalletId: UserWalletId) {
        val cancelKycConfirmDialogMessage = DialogMessage(
            title = resourceReference(R.string.tangempay_kyc_confirm_cancellation_alert_title),
            message = resourceReference(R.string.tangempay_kyc_confirm_cancellation_description),
            firstAction = EventMessageAction(
                title = resourceReference(R.string.common_not_now),
                onClick = { },
            ),
            secondAction = EventMessageAction(
                title = resourceReference(R.string.common_confirm),
                onClick = { disableTangemPay(userWalletId, IN_PROGRESS_SHEET_ORIGIN) },
            ),
        )
        val kycInfoBottomSheet = bottomSheetMessage {
            infoBlock {
                iconImage(res = com.tangem.core.ui.R.drawable.img_visa_notification)
                title = resourceReference(R.string.tangempay_kyc_in_progress)
                body = resourceReference(R.string.tangempay_kyc_in_progress_popup_description)
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_kyc_in_progress_notification_button)
                onClick = {
                    router.openTangemPayOnboarding(
                        TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.ContinueOnboarding(
                            userWalletId = userWalletId,
                            kycOrigin = IN_PROGRESS_SHEET_ORIGIN,
                        ),
                    )
                    closeBs()
                }
            }
            secondaryButton {
                text = resourceReference(R.string.tangempay_cancel_kyc)
                onClick = {
                    uiMessageSender.send(cancelKycConfirmDialogMessage)
                    closeBs()
                }
            }
        }

        uiMessageSender.send(kycInfoBottomSheet)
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

    private fun openEligibility(userWalletId: UserWalletId) {
        router.openTangemPayEligibility(userWalletId = userWalletId)
    }

    override fun onVerifiedClicked(userWalletId: UserWalletId) {
        router.openTangemPayVerified(userWalletId = userWalletId)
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

    override fun onKycRejectedOpenProfileClicked(userWalletId: UserWalletId) {
        router.openTangemPayOnboarding(
            mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.ContinueOnboarding(
                userWalletId = userWalletId,
                kycOrigin = REJECTED_SHEET_ORIGIN,
            ),
        )
    }

    override fun onKycRejectedGoToSupportClicked(customerId: String) {
        analyticsEventHandler.send(
            TangemPayAnalyticsEvents.KycContactSupportClicked(
                source = KycSource.REJECTED_SHEET,
                kycCase = KycCase.DECLINED,
            ),
        )
        goToSupportForRejectKyc(customerId)
    }

    override fun onKycRejectedHideKycClicked(userWalletId: UserWalletId) {
        disableTangemPay(userWalletId, REJECTED_SHEET_ORIGIN)
    }

    override fun onKycRejectedClicked(userWalletId: UserWalletId, customerId: String) {
        router.dialogNavigation.activate(
            configuration = WalletDialogConfig.KycRejected(
                walletId = userWalletId,
                customerId = customerId,
            ),
        )
    }

    private fun goToSupportForRejectKyc(customerId: String) {
        val context = paySupportRouting.context(source = PaySupportSource.KYC_REJECTED_POPUP, customerId = customerId)
        analyticsEventHandler.send(
            context?.toRequestSupportEvent() ?: Basic.ButtonSupport(source = AnalyticsParam.ScreensSources.TangemPay),
        )
        modelScope.launch {
            sendFeedbackEmailUseCase(
                type = FeedbackEmailType.TangemPay.KycRejected(
                    walletMetaInfo = WalletMetaInfo(
                        userWalletId = stateHolder.getSelectedWalletId(),
                    ),
                    customerId = customerId,
                ),
                paySupportContext = context,
            ).onLeft { error -> context?.let { openPaySupportAddress(error = error, sourceId = it.source.id) } }
        }
    }

    private fun openPaySupportAddress(error: NoMailAppError, sourceId: String) {
        router.dialogNavigation.activate(
            WalletDialogConfig.PaySupportAddress(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    override fun onOnboardingBannerClick(userWalletId: UserWalletId) {
        analyticsEventHandler.send(TangemPayAnalyticsEvents.PermanentBannerClicked())
        router.openTangemPayOnboarding(mode = TangemPayOnboardingFeatureEntry.TangemPayOnboarding.Mode.FromBannerOnMain)
    }

    override fun onOnboardingBannerCloseClick(userWalletId: UserWalletId) {
        modelScope.launch {
            stateHolder.update(transformer = TangemPayHideOnboardingStateTransformer(userWalletId))
            onboardingRepository.setHideMainOnboardingBanner(userWalletId)
        }
    }

    private fun disableTangemPay(userWalletId: UserWalletId, origin: KycOrigin) {
        analyticsEventHandler.send(
            TangemPayAnalyticsEvents.KycCancelled(source = origin.source, kycCase = origin.kycCase),
        )
        modelScope.launch {
            tangemPayOnboardingRepository.disableTangemPay(userWalletId)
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
}

private val IN_PROGRESS_SHEET_ORIGIN = KycOrigin(source = KycSource.IN_PROGRESS_SHEET, kycCase = KycCase.ON_REVIEW)
private val REJECTED_SHEET_ORIGIN = KycOrigin(source = KycSource.REJECTED_SHEET, kycCase = KycCase.DECLINED)
private val REGION_UNAVAILABLE_ROW_ORIGIN = KycOrigin(source = KycSource.ROW, kycCase = KycCase.REGION_UNAVAILABLE)