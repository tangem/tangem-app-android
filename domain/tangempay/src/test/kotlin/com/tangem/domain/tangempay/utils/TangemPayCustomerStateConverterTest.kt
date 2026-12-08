package com.tangem.domain.tangempay.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.CustomerStatus
import com.tangem.domain.tangempay.model.CustomerSummary.KycStatus
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.domain.tangempay.model.MoneyAccountActivationState
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.model.PaymentAccountActivationState
import com.tangem.domain.tangempay.model.PaymentAccountActivationState.Issuing
import com.tangem.domain.tangempay.model.TangemPayCustomerState
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState.Issuing as EurIssuing
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayCustomerStateConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN summary WHEN convert THEN expected customer state`(model: ConvertModel) {
        // Act
        val actual = TangemPayCustomerStateConverter.convert(model.summary)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        ConvertModel(
            name = "hidden flag is ignored",
            summary = summary(
                isHidden = true,
                kycStatus = KycStatus.APPROVED,
                payment = payment(COMPLETED),
                banking = banking(MoneyAccountUsd.Activation.Status.DEACTIVATED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.Deactivated,
            ),
        ),
        ConvertModel(
            name = "blocked customer",
            summary = summary(customerStatus = CustomerStatus.BLOCKED, payment = payment(COMPLETED)),
            expected = TangemPayCustomerState.Blocked,
        ),
        ConvertModel(
            name = "closed customer with opened product",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = KycStatus.APPROVED,
                payment = payment(COMPLETED),
                banking = banking(MoneyAccountUsd.Activation.Status.DEACTIVATED),
            ),
            expected = TangemPayCustomerState.Former(
                paymentAccount = PaymentAccountActivationState.Completed(CARDS),
                moneyAccountUsd = MoneyAccountActivationState.Deactivated,
                moneyAccountEur = null,
            ),
        ),
        ConvertModel(
            name = "closed customer without products",
            summary = summary(customerStatus = CustomerStatus.FORMER, kycStatus = KycStatus.APPROVED),
            expected = TangemPayCustomerState.Former(
                paymentAccount = PaymentAccountActivationState.NotStarted,
                moneyAccountUsd = MoneyAccountActivationState.NotStarted,
                moneyAccountEur = null,
            ),
        ),
        ConvertModel(
            name = "nothing started, kyc required",
            summary = summary(kycStatus = KycStatus.REQUIRED),
            expected = TangemPayCustomerState.KycRequired,
        ),
        ConvertModel(
            name = "nothing started, kyc in progress",
            summary = summary(kycStatus = KycStatus.IN_PROGRESS),
            expected = TangemPayCustomerState.KycInProgress,
        ),
        ConvertModel(
            name = "nothing started, kyc declined",
            summary = summary(kycStatus = KycStatus.DECLINED),
            expected = TangemPayCustomerState.KycDeclined,
        ),
        ConvertModel(
            name = "orders created before kyc wait for it",
            summary = summary(
                kycStatus = KycStatus.IN_PROGRESS,
                payment = payment(PROCESSING, PaymentAccount.Activation.Step.AWAITING_KYC),
                banking = banking(
                    status = MoneyAccountUsd.Activation.Status.PROCESSING,
                    step = MoneyAccountUsd.Activation.Step.AWAITING_KYC,
                ),
            ),
            expected = TangemPayCustomerState.KycInProgress,
        ),
        ConvertModel(
            name = "nothing started, kyc approved",
            summary = summary(kycStatus = KycStatus.APPROVED),
            expected = TangemPayCustomerState.KycApproved,
        ),
        ConvertModel(
            name = "both products unavailable",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(PaymentAccount.Activation.Status.UNAVAILABLE),
                banking = banking(MoneyAccountUsd.Activation.Status.UNAVAILABLE),
            ),
            expected = TangemPayCustomerState.KycApproved,
        ),
        ConvertModel(
            name = "payment issuing, money not started",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(PROCESSING, PaymentAccount.Activation.Step.ISSUING),
            ),
            expected = accounts(
                payment = Issuing(Issuing.Step.ISSUING),
                money = MoneyAccountActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "payment awaiting deposit, money unavailable",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(PROCESSING, PaymentAccount.Activation.Step.AWAITING_DEPOSIT),
                banking = banking(MoneyAccountUsd.Activation.Status.UNAVAILABLE),
            ),
            expected = accounts(
                payment = Issuing(Issuing.Step.AWAITING_DEPOSIT),
                money = MoneyAccountActivationState.Unavailable,
            ),
        ),
        ConvertModel(
            name = "processing without step read as issuing",
            summary = summary(kycStatus = KycStatus.APPROVED, payment = payment(PROCESSING)),
            expected = accounts(
                payment = Issuing(Issuing.Step.ISSUING),
                money = MoneyAccountActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "payment not started, money issuing",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                banking = banking(MoneyAccountUsd.Activation.Status.PROCESSING, MoneyAccountUsd.Activation.Step.ISSUING),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.Issuing(MoneyAccountActivationState.Issuing.Step.ISSUING),
            ),
        ),
        ConvertModel(
            name = "payment not started, money awaiting deposit",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                banking = banking(
                    status = MoneyAccountUsd.Activation.Status.PROCESSING,
                    step = MoneyAccountUsd.Activation.Step.AWAITING_DEPOSIT,
                ),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.Issuing(MoneyAccountActivationState.Issuing.Step.AWAITING_DEPOSIT),
            ),
        ),
        ConvertModel(
            name = "payment failed",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(
                    status = FAILED,
                    step = PaymentAccount.Activation.Step.AWAITING_DEPOSIT,
                    failureReason = PaymentAccount.Activation.FailureReason.DEPOSIT_TIMEOUT,
                ),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Failed(PaymentAccount.Activation.FailureReason.DEPOSIT_TIMEOUT),
                money = MoneyAccountActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "active: failed while awaiting kyc shows the failure",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = KycStatus.REQUIRED,
                payment = payment(
                    status = FAILED,
                    step = PaymentAccount.Activation.Step.AWAITING_KYC,
                    failureReason = PaymentAccount.Activation.FailureReason.TECHNICAL,
                ),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Failed(PaymentAccount.Activation.FailureReason.TECHNICAL),
                money = MoneyAccountActivationState.AwaitingKyc(KycStatus.REQUIRED),
            ),
        ),
        ConvertModel(
            name = "failed without reason read as technical",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                banking = banking(MoneyAccountUsd.Activation.Status.FAILED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.Failed(MoneyAccountUsd.Activation.FailureReason.TECHNICAL),
            ),
        ),
        ConvertModel(
            name = "payment completed, money deactivated",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(COMPLETED),
                banking = banking(MoneyAccountUsd.Activation.Status.DEACTIVATED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.Deactivated,
            ),
        ),
        ConvertModel(
            name = "active: kyc reset with opened payment and money in progress",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = KycStatus.REQUIRED,
                payment = payment(COMPLETED),
                banking = banking(MoneyAccountUsd.Activation.Status.PROCESSING, MoneyAccountUsd.Activation.Step.ISSUING),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.AwaitingKyc(KycStatus.REQUIRED),
            ),
        ),
        ConvertModel(
            name = "active: kyc declined with opened money and payment not started",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = KycStatus.DECLINED,
                banking = banking(MoneyAccountUsd.Activation.Status.COMPLETED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.AwaitingKyc(KycStatus.DECLINED),
                money = MoneyAccountActivationState.Completed,
            ),
        ),
        ConvertModel(
            name = "active: nothing started, kyc required",
            summary = summary(customerStatus = CustomerStatus.ACTIVE, kycStatus = KycStatus.REQUIRED),
            expected = TangemPayCustomerState.KycRequired,
        ),
        ConvertModel(
            name = "active: nothing started, kyc approved",
            summary = summary(customerStatus = CustomerStatus.ACTIVE, kycStatus = KycStatus.APPROVED),
            expected = TangemPayCustomerState.KycApproved,
        ),
        ConvertModel(
            name = "new: failed product hidden behind kyc",
            summary = summary(
                kycStatus = KycStatus.REQUIRED,
                payment = payment(
                    status = FAILED,
                    step = PaymentAccount.Activation.Step.AWAITING_KYC,
                    failureReason = PaymentAccount.Activation.FailureReason.TECHNICAL,
                ),
            ),
            expected = TangemPayCustomerState.KycRequired,
        ),
        ConvertModel(
            name = "new: completed products hidden behind kyc",
            summary = summary(
                kycStatus = KycStatus.DECLINED,
                payment = payment(COMPLETED),
                banking = banking(MoneyAccountUsd.Activation.Status.COMPLETED),
            ),
            expected = TangemPayCustomerState.KycDeclined,
        ),
        ConvertModel(
            name = "unknown customer: opened product hidden behind kyc",
            summary = summary(
                customerStatus = CustomerStatus.UNKNOWN,
                kycStatus = KycStatus.IN_PROGRESS,
                banking = banking(MoneyAccountUsd.Activation.Status.COMPLETED),
            ),
            expected = TangemPayCustomerState.KycInProgress,
        ),
        ConvertModel(
            name = "unknown customer with approved kyc shows accounts",
            summary = summary(
                customerStatus = CustomerStatus.UNKNOWN,
                kycStatus = KycStatus.APPROVED,
                payment = payment(COMPLETED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "unknown customer, nothing started, kyc approved",
            summary = summary(customerStatus = CustomerStatus.UNKNOWN, kycStatus = KycStatus.APPROVED),
            expected = TangemPayCustomerState.KycApproved,
        ),
        ConvertModel(
            name = "unknown kyc read as in progress",
            summary = summary(kycStatus = KycStatus.UNKNOWN),
            expected = TangemPayCustomerState.KycInProgress,
        ),
        ConvertModel(
            name = "unknown activation status read as processing",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(PaymentAccount.Activation.Status.UNKNOWN),
            ),
            expected = accounts(
                payment = Issuing(Issuing.Step.ISSUING),
                money = MoneyAccountActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "unknown step read as issuing",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(PROCESSING, PaymentAccount.Activation.Step.UNKNOWN),
            ),
            expected = accounts(
                payment = Issuing(Issuing.Step.ISSUING),
                money = MoneyAccountActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "cdd: both completed",
            summary = cddSummary(
                payment = payment(COMPLETED),
                banking = banking(MoneyAccountUsd.Activation.Status.COMPLETED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.Completed,
            ),
        ),
        ConvertModel(
            name = "cdd: money only",
            summary = cddSummary(banking = banking(MoneyAccountUsd.Activation.Status.COMPLETED)),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.Completed,
            ),
        ),
        ConvertModel(
            name = "cdd: payment issuing",
            summary = cddSummary(payment = payment(PROCESSING)),
            expected = accounts(
                payment = Issuing(Issuing.Step.ISSUING),
                money = MoneyAccountActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "cdd: money issuing",
            summary = cddSummary(banking = banking(MoneyAccountUsd.Activation.Status.PROCESSING)),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.Issuing(MoneyAccountActivationState.Issuing.Step.ISSUING),
            ),
        ),
        ConvertModel(
            name = "cdd: nothing started shows kyc",
            summary = cddSummary(),
            expected = TangemPayCustomerState.KycInProgress,
        ),
        ConvertModel(
            name = "cdd: unknown kyc is not cdd",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = KycStatus.UNKNOWN,
                banking = banking(MoneyAccountUsd.Activation.Status.COMPLETED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.AwaitingKyc(KycStatus.UNKNOWN),
                money = MoneyAccountActivationState.Completed,
            ),
        ),
        ConvertModel(
            name = "cdd: new customer still onboarding",
            summary = summary(customerStatus = CustomerStatus.NEW, kycStatus = KycStatus.IN_PROGRESS),
            expected = TangemPayCustomerState.KycInProgress,
        ),
        ConvertModel(
            name = "cdd: former unchanged",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = KycStatus.IN_PROGRESS,
                banking = banking(MoneyAccountUsd.Activation.Status.COMPLETED),
            ),
            expected = TangemPayCustomerState.Former(
                paymentAccount = PaymentAccountActivationState.AwaitingKyc(KycStatus.IN_PROGRESS),
                moneyAccountUsd = MoneyAccountActivationState.Completed,
                moneyAccountEur = null,
            ),
        ),
        ConvertModel(
            name = "eur: not started alone shows kyc",
            summary = summary(kycStatus = KycStatus.APPROVED, eur = eur(MoneyAccountEur.Activation.Status.NOT_STARTED)),
            expected = TangemPayCustomerState.KycApproved,
        ),
        ConvertModel(
            name = "eur: unavailable alone shows kyc",
            summary = summary(kycStatus = KycStatus.APPROVED, eur = eur(MoneyAccountEur.Activation.Status.UNAVAILABLE)),
            expected = TangemPayCustomerState.KycApproved,
        ),
        ConvertModel(
            name = "eur: order created before kyc waits for it",
            summary = summary(
                kycStatus = KycStatus.IN_PROGRESS,
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.AWAITING_KYC),
            ),
            expected = TangemPayCustomerState.KycInProgress,
        ),
        ConvertModel(
            name = "eur: awaiting kyc step with approved kyc read as additional kyc",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = KycStatus.APPROVED,
                payment = payment(COMPLETED),
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.AWAITING_KYC),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.AWAITING_ADDITIONAL_KYC),
            ),
        ),
        ConvertModel(
            name = "eur: active with kyc reset waits for kyc",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = KycStatus.REQUIRED,
                payment = payment(COMPLETED),
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.ISSUING),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.AwaitingKyc(KycStatus.REQUIRED),
                eur = MoneyAccountEurActivationState.AwaitingKyc(KycStatus.REQUIRED),
            ),
        ),
        ConvertModel(
            name = "eur: issuing alone shows accounts",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.ISSUING),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.ISSUING),
            ),
        ),
        ConvertModel(
            name = "eur: awaiting terms acceptance",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.AWAITING_TERMS_ACCEPTANCE),
            ),
        ),
        ConvertModel(
            name = "eur: awaiting verification action",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.AWAITING_VERIFICATION_ACTION),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.AWAITING_VERIFICATION_ACTION),
            ),
        ),
        ConvertModel(
            name = "eur: awaiting wallet signature",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.AWAITING_WALLET_SIGNATURE),
            ),
        ),
        ConvertModel(
            name = "eur: awaiting deposit",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eur = eur(EUR_PROCESSING, MoneyAccountEur.Activation.Step.AWAITING_DEPOSIT),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.AWAITING_DEPOSIT),
            ),
        ),
        ConvertModel(
            name = "eur: processing without step read as issuing",
            summary = summary(kycStatus = KycStatus.APPROVED, eur = eur(EUR_PROCESSING)),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.ISSUING),
            ),
        ),
        ConvertModel(
            name = "eur: unknown status and step read as issuing",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eur = eur(MoneyAccountEur.Activation.Status.UNKNOWN, MoneyAccountEur.Activation.Step.UNKNOWN),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Issuing(EurIssuing.Step.ISSUING),
            ),
        ),
        ConvertModel(
            name = "eur: failed with reason",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eur = eur(
                    status = MoneyAccountEur.Activation.Status.FAILED,
                    failureReason = MoneyAccountEur.Activation.FailureReason.EXPIRED,
                ),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Failed(MoneyAccountEur.Activation.FailureReason.EXPIRED),
            ),
        ),
        ConvertModel(
            name = "eur: failed without reason read as technical",
            summary = summary(kycStatus = KycStatus.APPROVED, eur = eur(MoneyAccountEur.Activation.Status.FAILED)),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Failed(MoneyAccountEur.Activation.FailureReason.TECHNICAL),
            ),
        ),
        ConvertModel(
            name = "eur: completed alone shows accounts",
            summary = summary(kycStatus = KycStatus.APPROVED, eur = eur(MoneyAccountEur.Activation.Status.COMPLETED)),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Completed,
            ),
        ),
        ConvertModel(
            name = "eur: deactivated alone shows accounts",
            summary = summary(kycStatus = KycStatus.APPROVED, eur = eur(MoneyAccountEur.Activation.Status.DEACTIVATED)),
            expected = accounts(
                payment = PaymentAccountActivationState.NotStarted,
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.Deactivated,
            ),
        ),
        ConvertModel(
            name = "eur: not started next to opened payment",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                payment = payment(COMPLETED),
                eur = eur(MoneyAccountEur.Activation.Status.NOT_STARTED),
            ),
            expected = accounts(
                payment = PaymentAccountActivationState.Completed(CARDS),
                money = MoneyAccountActivationState.NotStarted,
                eur = MoneyAccountEurActivationState.NotStarted,
            ),
        ),
        ConvertModel(
            name = "eur: former customer keeps eur state",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = KycStatus.APPROVED,
                eur = eur(MoneyAccountEur.Activation.Status.DEACTIVATED),
            ),
            expected = TangemPayCustomerState.Former(
                paymentAccount = PaymentAccountActivationState.NotStarted,
                moneyAccountUsd = MoneyAccountActivationState.NotStarted,
                moneyAccountEur = MoneyAccountEurActivationState.Deactivated,
            ),
        ),
    )

    private fun accounts(
        payment: PaymentAccountActivationState,
        money: MoneyAccountActivationState,
        eur: MoneyAccountEurActivationState? = null,
    ) = TangemPayCustomerState.Accounts(paymentAccount = payment, moneyAccountUsd = money, moneyAccountEur = eur)

    private fun payment(
        status: PaymentAccount.Activation.Status,
        step: PaymentAccount.Activation.Step? = null,
        failureReason: PaymentAccount.Activation.FailureReason? = null,
    ) = PaymentAccount.Activation(status = status, step = step, failureReason = failureReason)

    private fun banking(
        status: MoneyAccountUsd.Activation.Status,
        step: MoneyAccountUsd.Activation.Step? = null,
        failureReason: MoneyAccountUsd.Activation.FailureReason? = null,
    ) = MoneyAccountUsd.Activation(status = status, step = step, failureReason = failureReason)

    private fun eur(
        status: MoneyAccountEur.Activation.Status,
        step: MoneyAccountEur.Activation.Step? = null,
        failureReason: MoneyAccountEur.Activation.FailureReason? = null,
    ) = MoneyAccountEur.Activation(status = status, step = step, failureReason = failureReason)

    private fun summary(
        customerStatus: CustomerStatus = CustomerStatus.NEW,
        isHidden: Boolean = false,
        kycStatus: KycStatus = KycStatus.REQUIRED,
        payment: PaymentAccount.Activation = payment(PaymentAccount.Activation.Status.NOT_STARTED),
        banking: MoneyAccountUsd.Activation = banking(MoneyAccountUsd.Activation.Status.NOT_STARTED),
        eur: MoneyAccountEur.Activation? = null,
    ) = CustomerSummary(
        customerId = "customer_id",
        customerStatus = customerStatus,
        isHidden = isHidden,
        kycStatus = kycStatus,
        paymentAccount = PaymentAccount(id = null, activation = payment, cards = CARDS),
        moneyAccountUsd = MoneyAccountUsd(id = null, activation = banking),
        moneyAccountEur = eur?.let { MoneyAccountEur(id = null, orderId = null, activation = it) },
    )

    private fun cddSummary(
        payment: PaymentAccount.Activation = payment(PaymentAccount.Activation.Status.NOT_STARTED),
        banking: MoneyAccountUsd.Activation = banking(MoneyAccountUsd.Activation.Status.NOT_STARTED),
    ) = summary(
        customerStatus = CustomerStatus.ACTIVE,
        kycStatus = KycStatus.IN_PROGRESS,
        payment = payment,
        banking = banking,
    )

    data class ConvertModel(
        val name: String,
        val summary: CustomerSummary,
        val expected: TangemPayCustomerState,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val PROCESSING = PaymentAccount.Activation.Status.PROCESSING
        val FAILED = PaymentAccount.Activation.Status.FAILED
        val COMPLETED = PaymentAccount.Activation.Status.COMPLETED
        val EUR_PROCESSING = MoneyAccountEur.Activation.Status.PROCESSING
        val CARDS = CustomerSummary.Cards(active = 1, frozen = 1, pending = 1)
    }
}