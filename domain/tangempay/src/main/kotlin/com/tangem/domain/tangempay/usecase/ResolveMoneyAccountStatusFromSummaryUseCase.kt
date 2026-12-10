package com.tangem.domain.tangempay.usecase

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.Action as RequiredAction
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.Activating.Step as ActivatingStep
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.Failed.Reason as FailedReason
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur.Activation.FailureReason as MoneyAccountEurFailureReason
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd.Activation.FailureReason as MoneyAccountUsdFailureReason
import com.tangem.domain.tangempay.model.MoneyAccountActivationState
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.PaymentAccountActivationState
import com.tangem.domain.tangempay.model.TangemPayCustomerState
import com.tangem.domain.tangempay.order.AcceptedTermsOrdersStore
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.utils.TangemPayCustomerStateConverter

class ResolveMoneyAccountStatusFromSummaryUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val acceptedTermsOrdersStore: AcceptedTermsOrdersStore,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        summary: CustomerSummary,
        currency: MoneyAccountCurrency,
    ): MoneyAccountStatusValue? {
        val state = TangemPayCustomerStateConverter.convert(summary)
        return when (state) {
            TangemPayCustomerState.KycRequired,
            TangemPayCustomerState.KycInProgress,
            TangemPayCustomerState.KycDeclined,
            TangemPayCustomerState.KycApproved,
            TangemPayCustomerState.Blocked,
            -> {
                MoneyAccountStatusValue.Empty
            }
            is TangemPayCustomerState.Former -> when (currency) {
                MoneyAccountCurrency.USD -> usdAccount(
                    moneyAccount = state.moneyAccountUsd,
                    paymentAccount = state.paymentAccount,
                    summary = summary,
                    isFormer = true,
                )
                MoneyAccountCurrency.EUR -> eurAccount(
                    userWalletId = userWalletId,
                    moneyAccount = state.moneyAccountEur,
                    paymentAccount = state.paymentAccount,
                    summary = summary,
                    isFormer = true,
                )
            }
            is TangemPayCustomerState.Accounts -> when (currency) {
                MoneyAccountCurrency.USD -> usdAccount(
                    moneyAccount = state.moneyAccountUsd,
                    paymentAccount = state.paymentAccount,
                    summary = summary,
                    isFormer = false,
                )
                MoneyAccountCurrency.EUR -> eurAccount(
                    userWalletId = userWalletId,
                    moneyAccount = state.moneyAccountEur,
                    paymentAccount = state.paymentAccount,
                    summary = summary,
                    isFormer = false,
                )
            }
        }
    }

    private fun usdAccount(
        paymentAccount: PaymentAccountActivationState,
        moneyAccount: MoneyAccountActivationState,
        summary: CustomerSummary,
        isFormer: Boolean,
    ): MoneyAccountStatusValue? {
        return when (moneyAccount) {
            MoneyAccountActivationState.NotStarted -> notStarted(
                paymentAccount = paymentAccount,
                summary = summary,
                isFormer = isFormer,
            )

            MoneyAccountActivationState.Unavailable,
            is MoneyAccountActivationState.AwaitingKyc,
            -> {
                MoneyAccountStatusValue.Empty
            }

            is MoneyAccountActivationState.Failed -> failed(
                reason = moneyAccount.reason.toFailedReason(),
                summary = summary,
                isFormer = isFormer,
            )

            is MoneyAccountActivationState.Issuing -> activating(
                summary = summary,
                step = when (moneyAccount.step) {
                    MoneyAccountActivationState.Issuing.Step.ISSUING -> ActivatingStep.ISSUING
                    MoneyAccountActivationState.Issuing.Step.AWAITING_DEPOSIT -> ActivatingStep.AWAITING_DEPOSIT
                },
            )

            MoneyAccountActivationState.Deactivated,
            MoneyAccountActivationState.Completed,
            -> null
        }
    }

    private suspend fun eurAccount(
        userWalletId: UserWalletId,
        paymentAccount: PaymentAccountActivationState,
        moneyAccount: MoneyAccountEurActivationState?,
        summary: CustomerSummary,
        isFormer: Boolean,
    ): MoneyAccountStatusValue? {
        return when (moneyAccount) {
            MoneyAccountEurActivationState.NotStarted -> notStarted(
                paymentAccount = paymentAccount,
                summary = summary,
                isFormer = isFormer,
            )

            // TODO v_rodionov: remove null branch once MoneyAccountFeatureToggles.isEurEnabled is removed
            null,
            MoneyAccountEurActivationState.Unavailable,
            is MoneyAccountEurActivationState.AwaitingKyc,
            -> {
                MoneyAccountStatusValue.Empty
            }

            is MoneyAccountEurActivationState.Failed -> failed(
                reason = moneyAccount.reason.toFailedReason(),
                summary = summary,
                isFormer = isFormer,
            )

            is MoneyAccountEurActivationState.Issuing -> eurIssuing(
                userWalletId = userWalletId,
                step = moneyAccount.step,
                summary = summary,
            )

            MoneyAccountEurActivationState.Deactivated,
            MoneyAccountEurActivationState.Completed,
            -> null
        }
    }

    private suspend fun eurIssuing(
        userWalletId: UserWalletId,
        step: MoneyAccountEurActivationState.Issuing.Step,
        summary: CustomerSummary,
    ): MoneyAccountStatusValue {
        val orderId = summary.moneyAccountEur?.orderId
        val isAccountCreated = summary.moneyAccountEur?.id != null

        if (orderId == null) {
            return activating(summary = summary, step = step.toActivatingStep(isAccountCreated))
        }

        // TODO v_rodionov: #[REDACTED_TASK_KEY] remove once the backend moves the order off AWAITING_TERMS_ACCEPTANCE on accept
        if (step != MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE) {
            acceptedTermsOrdersStore.reset(orderId)
        } else if (acceptedTermsOrdersStore.isAccepted(orderId)) {
            return activating(summary = summary, step = step.toActivatingStep(isAccountCreated))
        }

        val action = when (step) {
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_ADDITIONAL_KYC -> {
                RequiredAction.CompleteAdditionalKyc
            }
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_VERIFICATION_ACTION -> {
                val verificationUrl = getVerificationUrl(userWalletId = userWalletId, orderId = orderId)
                if (verificationUrl == null) {
                    return MoneyAccountStatusValue.Error.Unavailable
                } else {
                    RequiredAction.CompleteVerification(verificationUrl = verificationUrl)
                }
            }
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE -> {
                val termsDocuments = getTermsDocuments(userWalletId = userWalletId, orderId = orderId)
                if (termsDocuments == null) {
                    return MoneyAccountStatusValue.Error.Unavailable
                } else {
                    RequiredAction.AcceptTerms(termsDocuments = termsDocuments)
                }
            }
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE -> RequiredAction.SignWalletMessage
            MoneyAccountEurActivationState.Issuing.Step.ISSUING,
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_DEPOSIT,
            -> return activating(summary = summary, step = step.toActivatingStep(isAccountCreated))
        }

        return MoneyAccountStatusValue.Onboarding.ActionRequired(
            source = StatusSource.ACTUAL,
            customerId = summary.customerId,
            orderId = orderId,
            action = action,
        )
    }

    private suspend fun getTermsDocuments(userWalletId: UserWalletId, orderId: String): List<TermsDocument>? {
        return getMoonpayOrderDetails(userWalletId = userWalletId, orderId = orderId)
            ?.termsDocuments
            ?.takeIf { it.isNotEmpty() }
            ?.map { document ->
                TermsDocument(id = document.id, displayName = document.displayName, url = document.url)
            }
    }

    private suspend fun getVerificationUrl(userWalletId: UserWalletId, orderId: String): String? {
        return getMoonpayOrderDetails(userWalletId = userWalletId, orderId = orderId)
            ?.verificationUrl
            ?.takeIf { it.isNotBlank() }
    }

    private suspend fun getMoonpayOrderDetails(
        userWalletId: UserWalletId,
        orderId: String,
    ): OrderDetails.AccountIssueBankingMoonpay? {
        val order = orderRepository.getOrder(userWalletId = userWalletId, orderId = orderId).getOrNull()
        return order?.details as? OrderDetails.AccountIssueBankingMoonpay
    }

    private fun MoneyAccountEurActivationState.Issuing.Step.toActivatingStep(
        isAccountCreated: Boolean,
    ): ActivatingStep = when (this) {
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_DEPOSIT -> ActivatingStep.AWAITING_DEPOSIT
        MoneyAccountEurActivationState.Issuing.Step.ISSUING,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_ADDITIONAL_KYC,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_VERIFICATION_ACTION,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE,
        -> if (isAccountCreated) ActivatingStep.ISSUING else ActivatingStep.VERIFICATION
    }

    private fun notStarted(
        paymentAccount: PaymentAccountActivationState,
        summary: CustomerSummary,
        isFormer: Boolean,
    ): MoneyAccountStatusValue {
        val hasPayAccount = paymentAccount is PaymentAccountActivationState.Completed
        return if (isFormer || !hasPayAccount) {
            MoneyAccountStatusValue.Empty
        } else {
            MoneyAccountStatusValue.Onboarding.NotStarted(
                source = StatusSource.ACTUAL,
                customerId = summary.customerId,
            )
        }
    }

    private fun failed(reason: FailedReason, summary: CustomerSummary, isFormer: Boolean): MoneyAccountStatusValue {
        return if (isFormer) {
            MoneyAccountStatusValue.Empty
        } else {
            MoneyAccountStatusValue.Onboarding.Failed(
                source = StatusSource.ACTUAL,
                customerId = summary.customerId,
                reason = reason,
            )
        }
    }

    private fun activating(summary: CustomerSummary, step: ActivatingStep): MoneyAccountStatusValue.Onboarding {
        return MoneyAccountStatusValue.Onboarding.Activating(
            source = StatusSource.ACTUAL,
            customerId = summary.customerId,
            step = step,
        )
    }

    private fun MoneyAccountUsdFailureReason.toFailedReason(): FailedReason = when (this) {
        MoneyAccountUsdFailureReason.RAIN_REJECTED -> FailedReason.REJECTED
        MoneyAccountUsdFailureReason.TECHNICAL -> FailedReason.TECHNICAL
        MoneyAccountUsdFailureReason.UNKNOWN -> FailedReason.UNKNOWN
    }

    private fun MoneyAccountEurFailureReason.toFailedReason(): FailedReason = when (this) {
        MoneyAccountEurFailureReason.MOONPAY_REJECTED -> FailedReason.REJECTED
        MoneyAccountEurFailureReason.EXPIRED -> FailedReason.EXPIRED
        MoneyAccountEurFailureReason.TECHNICAL -> FailedReason.TECHNICAL
        MoneyAccountEurFailureReason.UNKNOWN -> FailedReason.UNKNOWN
    }
}