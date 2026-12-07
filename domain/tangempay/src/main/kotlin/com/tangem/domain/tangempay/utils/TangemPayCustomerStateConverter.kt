package com.tangem.domain.tangempay.utils

import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.*
import com.tangem.domain.tangempay.model.MoneyAccountActivationState
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.model.PaymentAccountActivationState
import com.tangem.domain.tangempay.model.PaymentAccountActivationState.Issuing
import com.tangem.domain.tangempay.model.TangemPayCustomerState
import com.tangem.domain.tangempay.model.MoneyAccountActivationState.Issuing.Step as MoneyAccountIssuingStep
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState.Issuing.Step as MoneyAccountEurIssuingStep

object TangemPayCustomerStateConverter {

    fun convert(value: CustomerSummary): TangemPayCustomerState = when (value.customerStatus) {
        CustomerStatus.BLOCKED -> TangemPayCustomerState.Blocked
        CustomerStatus.FORMER -> TangemPayCustomerState.Former(
            paymentAccount = convertPaymentAccount(value),
            moneyAccountUsd = convertMoneyAccountUsd(value),
            moneyAccountEur = convertMoneyAccountEur(value),
        )
        CustomerStatus.ACTIVE -> convertAccountsOrKyc(value)
        CustomerStatus.NEW, CustomerStatus.UNKNOWN -> if (value.kycStatus == KycStatus.APPROVED) {
            convertAccountsOrKyc(value)
        } else {
            convertKyc(value.kycStatus)
        }
    }

    private fun convertAccountsOrKyc(value: CustomerSummary): TangemPayCustomerState {
        val payment = convertPaymentAccount(value)
        val moneyUsd = convertMoneyAccountUsd(value)
        val moneyEur = convertMoneyAccountEur(value)
        val isPaymentActivationStarted = payment.isActivationStarted()
        val isMoneyActivationStarted = moneyUsd.isActivationStarted() || moneyEur?.isActivationStarted() == true
        return if (isPaymentActivationStarted || isMoneyActivationStarted) {
            TangemPayCustomerState.Accounts(
                paymentAccount = payment,
                moneyAccountUsd = moneyUsd,
                moneyAccountEur = moneyEur,
            )
        } else {
            convertKyc(value.kycStatus)
        }
    }

    private fun convertKyc(kycStatus: KycStatus): TangemPayCustomerState = when (kycStatus) {
        KycStatus.REQUIRED -> TangemPayCustomerState.KycRequired
        KycStatus.IN_PROGRESS, KycStatus.UNKNOWN -> TangemPayCustomerState.KycInProgress
        KycStatus.DECLINED -> TangemPayCustomerState.KycDeclined
        KycStatus.APPROVED -> TangemPayCustomerState.KycApproved
    }

    private fun convertPaymentAccount(value: CustomerSummary): PaymentAccountActivationState {
        val activation = value.paymentAccount.activation
        return when (activation.status) {
            PaymentAccount.Activation.Status.COMPLETED -> {
                PaymentAccountActivationState.Completed(cards = value.paymentAccount.cards)
            }
            PaymentAccount.Activation.Status.FAILED -> PaymentAccountActivationState.Failed(
                reason = activation.failureReason ?: PaymentAccount.Activation.FailureReason.TECHNICAL,
            )
            PaymentAccount.Activation.Status.UNAVAILABLE -> PaymentAccountActivationState.Unavailable
            PaymentAccount.Activation.Status.NOT_STARTED,
            PaymentAccount.Activation.Status.PROCESSING,
            PaymentAccount.Activation.Status.UNKNOWN,
            -> when {
                !value.isKycPassed -> PaymentAccountActivationState.AwaitingKyc(value.kycStatus)
                activation.status == PaymentAccount.Activation.Status.NOT_STARTED -> {
                    PaymentAccountActivationState.NotStarted
                }
                activation.step == PaymentAccount.Activation.Step.AWAITING_DEPOSIT -> {
                    Issuing(step = Issuing.Step.AWAITING_DEPOSIT)
                }
                else -> Issuing(step = Issuing.Step.ISSUING)
            }
        }
    }

    private fun convertMoneyAccountUsd(value: CustomerSummary): MoneyAccountActivationState {
        val activation = value.moneyAccountUsd.activation
        return when (activation.status) {
            MoneyAccountUsd.Activation.Status.COMPLETED -> MoneyAccountActivationState.Completed
            MoneyAccountUsd.Activation.Status.DEACTIVATED -> MoneyAccountActivationState.Deactivated
            MoneyAccountUsd.Activation.Status.FAILED -> MoneyAccountActivationState.Failed(
                reason = activation.failureReason ?: MoneyAccountUsd.Activation.FailureReason.TECHNICAL,
            )
            MoneyAccountUsd.Activation.Status.UNAVAILABLE -> MoneyAccountActivationState.Unavailable
            MoneyAccountUsd.Activation.Status.NOT_STARTED,
            MoneyAccountUsd.Activation.Status.PROCESSING,
            MoneyAccountUsd.Activation.Status.UNKNOWN,
            -> when {
                !value.isKycPassed -> MoneyAccountActivationState.AwaitingKyc(value.kycStatus)
                activation.status == MoneyAccountUsd.Activation.Status.NOT_STARTED -> {
                    MoneyAccountActivationState.NotStarted
                }
                activation.step == MoneyAccountUsd.Activation.Step.AWAITING_DEPOSIT -> {
                    MoneyAccountActivationState.Issuing(step = MoneyAccountIssuingStep.AWAITING_DEPOSIT)
                }
                else -> MoneyAccountActivationState.Issuing(step = MoneyAccountIssuingStep.ISSUING)
            }
        }
    }

    private fun convertMoneyAccountEur(value: CustomerSummary): MoneyAccountEurActivationState? {
        val activation = value.moneyAccountEur?.activation ?: return null
        return when (activation.status) {
            MoneyAccountEur.Activation.Status.COMPLETED -> MoneyAccountEurActivationState.Completed
            MoneyAccountEur.Activation.Status.DEACTIVATED -> MoneyAccountEurActivationState.Deactivated
            MoneyAccountEur.Activation.Status.FAILED -> MoneyAccountEurActivationState.Failed(
                reason = activation.failureReason ?: MoneyAccountEur.Activation.FailureReason.TECHNICAL,
            )
            MoneyAccountEur.Activation.Status.UNAVAILABLE -> MoneyAccountEurActivationState.Unavailable
            MoneyAccountEur.Activation.Status.NOT_STARTED,
            MoneyAccountEur.Activation.Status.PROCESSING,
            MoneyAccountEur.Activation.Status.UNKNOWN,
            -> when {
                !value.isKycPassed -> MoneyAccountEurActivationState.AwaitingKyc(value.kycStatus)
                activation.status == MoneyAccountEur.Activation.Status.NOT_STARTED -> {
                    MoneyAccountEurActivationState.NotStarted
                }
                else -> MoneyAccountEurActivationState.Issuing(step = activation.step.toIssuingStep())
            }
        }
    }

    private fun MoneyAccountEur.Activation.Step?.toIssuingStep(): MoneyAccountEurIssuingStep = when (this) {
        MoneyAccountEur.Activation.Step.AWAITING_KYC -> MoneyAccountEurIssuingStep.AWAITING_ADDITIONAL_KYC
        MoneyAccountEur.Activation.Step.AWAITING_DEPOSIT -> MoneyAccountEurIssuingStep.AWAITING_DEPOSIT
        MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE -> {
            MoneyAccountEurIssuingStep.AWAITING_TERMS_ACCEPTANCE
        }
        MoneyAccountEur.Activation.Step.AWAITING_VERIFICATION_ACTION -> {
            MoneyAccountEurIssuingStep.AWAITING_VERIFICATION_ACTION
        }
        MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE -> {
            MoneyAccountEurIssuingStep.AWAITING_WALLET_SIGNATURE
        }
        MoneyAccountEur.Activation.Step.ISSUING,
        MoneyAccountEur.Activation.Step.UNKNOWN,
        null,
        -> MoneyAccountEurIssuingStep.ISSUING
    }
}

private val CustomerSummary.isKycPassed: Boolean
    get() = kycStatus == KycStatus.APPROVED || isKycAdditionalInfoRequested

private val CustomerSummary.isKycAdditionalInfoRequested: Boolean
    get() = customerStatus == CustomerStatus.ACTIVE && kycStatus == KycStatus.IN_PROGRESS

private fun PaymentAccountActivationState.isActivationStarted(): Boolean = when (this) {
    PaymentAccountActivationState.NotStarted,
    PaymentAccountActivationState.Unavailable,
    is PaymentAccountActivationState.AwaitingKyc,
    -> false
    is Issuing,
    is PaymentAccountActivationState.Failed,
    is PaymentAccountActivationState.Completed,
    -> true
}

private fun MoneyAccountActivationState.isActivationStarted(): Boolean = when (this) {
    MoneyAccountActivationState.NotStarted,
    MoneyAccountActivationState.Unavailable,
    is MoneyAccountActivationState.AwaitingKyc,
    -> false
    is MoneyAccountActivationState.Issuing,
    is MoneyAccountActivationState.Failed,
    MoneyAccountActivationState.Completed,
    MoneyAccountActivationState.Deactivated,
    -> true
}

private fun MoneyAccountEurActivationState.isActivationStarted(): Boolean = when (this) {
    MoneyAccountEurActivationState.NotStarted,
    MoneyAccountEurActivationState.Unavailable,
    is MoneyAccountEurActivationState.AwaitingKyc,
    -> false
    is MoneyAccountEurActivationState.Issuing,
    is MoneyAccountEurActivationState.Failed,
    MoneyAccountEurActivationState.Completed,
    MoneyAccountEurActivationState.Deactivated,
    -> true
}