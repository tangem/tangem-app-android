package com.tangem.domain.tangempay.usecase

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.Action as RequiredAction
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.Activating.Step as ActivatingStep
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.Failed.Reason as FailedReason
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur.Activation.FailureReason as MoneyAccountEurFailureReason
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd.Activation.FailureReason as MoneyAccountUsdFailureReason
import com.tangem.domain.tangempay.model.MoneyAccountActivationState
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.model.PaymentAccountActivationState
import com.tangem.domain.tangempay.model.TangemPayCustomerState
import com.tangem.domain.tangempay.utils.TangemPayCustomerStateConverter

class ResolveMoneyAccountStatusFromSummaryUseCase {

    operator fun invoke(summary: CustomerSummary, currency: MoneyAccountCurrency): MoneyAccountStatusValue? {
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

    private fun eurAccount(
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

            is MoneyAccountEurActivationState.Issuing -> eurIssuing(step = moneyAccount.step, summary = summary)

            MoneyAccountEurActivationState.Deactivated,
            MoneyAccountEurActivationState.Completed,
            -> null
        }
    }

    private fun eurIssuing(
        step: MoneyAccountEurActivationState.Issuing.Step,
        summary: CustomerSummary,
    ): MoneyAccountStatusValue.Onboarding {
        val action = when (step) {
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_ADDITIONAL_KYC -> {
                RequiredAction.CompleteAdditionalKyc
            }
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_VERIFICATION_ACTION -> {
                RequiredAction.CompleteVerification
            }
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE -> {
                // TODO v_rodionov: #[REDACTED_TASK_KEY] pass terms documents from the order instead of an empty list
                RequiredAction.AcceptTerms(termsDocuments = emptyList())
            }
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE -> RequiredAction.SignWalletMessage
            MoneyAccountEurActivationState.Issuing.Step.ISSUING,
            MoneyAccountEurActivationState.Issuing.Step.AWAITING_DEPOSIT,
            -> null
        }
        val orderId = summary.moneyAccountEur?.orderId

        return if (action != null && orderId != null) {
            MoneyAccountStatusValue.Onboarding.ActionRequired(
                source = StatusSource.ACTUAL,
                customerId = summary.customerId,
                orderId = orderId,
                action = action,
            )
        } else {
            activating(summary = summary, step = step.toActivatingStep())
        }
    }

    private fun MoneyAccountEurActivationState.Issuing.Step.toActivatingStep(): ActivatingStep = when (this) {
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_DEPOSIT -> ActivatingStep.AWAITING_DEPOSIT
        MoneyAccountEurActivationState.Issuing.Step.ISSUING,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_ADDITIONAL_KYC,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_VERIFICATION_ACTION,
        MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE,
        -> ActivatingStep.ISSUING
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