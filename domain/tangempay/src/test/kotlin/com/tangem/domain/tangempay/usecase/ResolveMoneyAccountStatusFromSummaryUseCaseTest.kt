package com.tangem.domain.tangempay.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.CustomerStatus
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.domain.tangempay.model.CustomerSummary.KycStatus as SummaryKycStatus

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ResolveMoneyAccountStatusFromSummaryUseCaseTest {

    private val useCase = ResolveMoneyAccountStatusFromSummaryUseCase()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN summary WHEN invoke THEN expected status`(model: ResolveModel) {
        // Act
        val actual = useCase(model.summary)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ResolveModel(
            name = "blocked",
            summary = summary(customerStatus = CustomerStatus.BLOCKED),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "closed without account",
            summary = summary(customerStatus = CustomerStatus.FORMER),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "closed with deactivated account requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.DEACTIVATED,
            ),
            expected = null,
        ),
        ResolveModel(
            name = "closed with completed account requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.COMPLETED,
            ),
            expected = null,
        ),
        ResolveModel(
            name = "not started before kyc",
            summary = summary(kycStatus = SummaryKycStatus.REQUIRED),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "not started after kyc",
            summary = summary(kycStatus = SummaryKycStatus.APPROVED),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "not started while payment issuing",
            summary = summary(
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.PROCESSING,
                paymentStep = PaymentAccount.Activation.Step.ISSUING,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "not started while payment failed",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.FAILED,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "not started while payment unavailable",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.UNAVAILABLE,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "not started while payment completed",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.COMPLETED,
            ),
            expected = MoneyAccountStatusValue.Onboarding.NotStarted(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
            ),
        ),
        ResolveModel(
            name = "closed with not started account",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.COMPLETED,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "unavailable",
            summary = summary(
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.UNAVAILABLE,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "processing awaits kyc",
            summary = summary(
                kycStatus = SummaryKycStatus.IN_PROGRESS,
                banking = MoneyAccountUsd.Activation.Status.PROCESSING,
                bankingStep = MoneyAccountUsd.Activation.Step.AWAITING_KYC,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "processing awaits kyc after reset while payment completed",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.REQUIRED,
                payment = PaymentAccount.Activation.Status.COMPLETED,
                banking = MoneyAccountUsd.Activation.Status.PROCESSING,
                bankingStep = MoneyAccountUsd.Activation.Step.AWAITING_KYC,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "processing issuing",
            summary = summary(
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.PROCESSING,
                bankingStep = MoneyAccountUsd.Activation.Step.ISSUING,
            ),
            expected = MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
                step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
            ),
        ),
        ResolveModel(
            name = "processing awaiting deposit",
            summary = summary(
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.PROCESSING,
                bankingStep = MoneyAccountUsd.Activation.Step.AWAITING_DEPOSIT,
            ),
            expected = MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
                step = MoneyAccountStatusValue.Onboarding.Activating.Step.AWAITING_DEPOSIT,
            ),
        ),
        ResolveModel(
            name = "failed",
            summary = summary(
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.FAILED,
                bankingStep = MoneyAccountUsd.Activation.Step.ISSUING,
                bankingFailureReason = MoneyAccountUsd.Activation.FailureReason.RAIN_REJECTED,
            ),
            expected = MoneyAccountStatusValue.Onboarding.Failed(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
                reason = MoneyAccountStatusValue.Onboarding.Failed.Reason.REJECTED,
            ),
        ),
        ResolveModel(
            name = "closed with failed account",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.FAILED,
                bankingStep = MoneyAccountUsd.Activation.Step.ISSUING,
                bankingFailureReason = MoneyAccountUsd.Activation.FailureReason.TECHNICAL,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "completed requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.COMPLETED,
            ),
            expected = null,
        ),
        ResolveModel(
            name = "deactivated requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                banking = MoneyAccountUsd.Activation.Status.DEACTIVATED,
            ),
            expected = null,
        ),
        ResolveModel(
            name = "cdd: completed money account requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.IN_PROGRESS,
                banking = MoneyAccountUsd.Activation.Status.COMPLETED,
            ),
            expected = null,
        ),
        ResolveModel(
            name = "cdd: money issuing",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.IN_PROGRESS,
                banking = MoneyAccountUsd.Activation.Status.PROCESSING,
            ),
            expected = MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
                step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
            ),
        ),
        ResolveModel(
            name = "cdd: money not started",
            summary = summary(customerStatus = CustomerStatus.ACTIVE, kycStatus = SummaryKycStatus.IN_PROGRESS),
            expected = MoneyAccountStatusValue.Empty,
        ),
    )

    private fun summary(
        customerStatus: CustomerStatus = CustomerStatus.NEW,
        kycStatus: SummaryKycStatus = SummaryKycStatus.REQUIRED,
        payment: PaymentAccount.Activation.Status = PaymentAccount.Activation.Status.NOT_STARTED,
        paymentStep: PaymentAccount.Activation.Step? = null,
        banking: MoneyAccountUsd.Activation.Status = MoneyAccountUsd.Activation.Status.NOT_STARTED,
        bankingStep: MoneyAccountUsd.Activation.Step? = null,
        bankingFailureReason: MoneyAccountUsd.Activation.FailureReason? = null,
    ) = CustomerSummary(
        customerId = CUSTOMER_ID,
        customerStatus = customerStatus,
        isHidden = false,
        kycStatus = kycStatus,
        paymentAccount = PaymentAccount(
            id = null,
            activation = PaymentAccount.Activation(status = payment, step = paymentStep, failureReason = null),
            cards = CustomerSummary.Cards(active = 0, frozen = 0, pending = 0),
        ),
        moneyAccountUsd = MoneyAccountUsd(
            id = null,
            activation = MoneyAccountUsd.Activation(
                status = banking,
                step = bankingStep,
                failureReason = bankingFailureReason,
            ),
        ),
        moneyAccountEur = CustomerSummary.MoneyAccountEur(
            id = null,
            orderId = null,
            activation = CustomerSummary.MoneyAccountEur.Activation(
                status = CustomerSummary.MoneyAccountEur.Activation.Status.NOT_STARTED,
                step = null,
                failureReason = null,
            ),
        ),
    )

    data class ResolveModel(
        val name: String,
        val summary: CustomerSummary,
        val expected: MoneyAccountStatusValue?,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val CUSTOMER_ID = "customer_id"
    }
}