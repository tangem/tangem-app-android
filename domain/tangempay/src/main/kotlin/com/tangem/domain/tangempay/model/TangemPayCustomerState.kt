package com.tangem.domain.tangempay.model

sealed interface TangemPayCustomerState {

    data object Blocked : TangemPayCustomerState

    data object KycRequired : TangemPayCustomerState
    data object KycInProgress : TangemPayCustomerState
    data object KycDeclined : TangemPayCustomerState
    data object KycApproved : TangemPayCustomerState

    data class Accounts(
        val paymentAccount: PaymentAccountActivationState,
        val moneyAccountUsd: MoneyAccountActivationState,
        // TODO v_rodionov: make non-null with UNAVAILABLE fallback
        //  once MoneyAccountFeatureToggles.isEurEnabled is removed
        val moneyAccountEur: MoneyAccountEurActivationState?,
    ) : TangemPayCustomerState

    data class Former(
        val paymentAccount: PaymentAccountActivationState,
        val moneyAccountUsd: MoneyAccountActivationState,
        // TODO v_rodionov: make non-null with UNAVAILABLE fallback
        //  once MoneyAccountFeatureToggles.isEurEnabled is removed
        val moneyAccountEur: MoneyAccountEurActivationState?,
    ) : TangemPayCustomerState
}

sealed interface PaymentAccountActivationState {

    data object NotStarted : PaymentAccountActivationState
    data object Unavailable : PaymentAccountActivationState

    data class AwaitingKyc(val kycStatus: CustomerSummary.KycStatus) : PaymentAccountActivationState

    data class Issuing(val step: Step) : PaymentAccountActivationState {
        enum class Step {
            ISSUING,
            AWAITING_DEPOSIT,
        }
    }

    data class Failed(
        val reason: CustomerSummary.PaymentAccount.Activation.FailureReason,
    ) : PaymentAccountActivationState

    data class Completed(val cards: CustomerSummary.Cards) : PaymentAccountActivationState
}

sealed interface MoneyAccountActivationState {

    data object NotStarted : MoneyAccountActivationState
    data object Unavailable : MoneyAccountActivationState

    data class AwaitingKyc(val kycStatus: CustomerSummary.KycStatus) : MoneyAccountActivationState

    data class Issuing(val step: Step) : MoneyAccountActivationState {
        enum class Step {
            ISSUING,
            AWAITING_DEPOSIT,
        }
    }

    data class Failed(
        val reason: CustomerSummary.MoneyAccountUsd.Activation.FailureReason,
    ) : MoneyAccountActivationState

    data object Completed : MoneyAccountActivationState
    data object Deactivated : MoneyAccountActivationState
}

sealed interface MoneyAccountEurActivationState {

    data object NotStarted : MoneyAccountEurActivationState
    data object Unavailable : MoneyAccountEurActivationState

    data class AwaitingKyc(val kycStatus: CustomerSummary.KycStatus) : MoneyAccountEurActivationState

    data class Issuing(val step: Step) : MoneyAccountEurActivationState {
        enum class Step {
            AWAITING_ADDITIONAL_KYC,
            AWAITING_DEPOSIT,
            AWAITING_TERMS_ACCEPTANCE,
            AWAITING_VERIFICATION_ACTION,
            AWAITING_WALLET_SIGNATURE,
            ISSUING,
        }
    }

    data class Failed(
        val reason: CustomerSummary.MoneyAccountEur.Activation.FailureReason,
    ) : MoneyAccountEurActivationState

    data object Completed : MoneyAccountEurActivationState
    data object Deactivated : MoneyAccountEurActivationState
}