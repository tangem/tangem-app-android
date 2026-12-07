package com.tangem.domain.tangempay.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.CustomerStatus
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.domain.tangempay.model.CustomerSummary.KycStatus as SummaryKycStatus

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ResolveMoneyAccountStatusFromSummaryUseCaseTest {

    private val useCase = ResolveMoneyAccountStatusFromSummaryUseCase()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN summary WHEN invoke for usd THEN expected status`(model: ResolveModel) {
        // Act
        val actual = useCase(model.summary, MoneyAccountCurrency.USD)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideEurTestModels")
    fun `GIVEN summary WHEN invoke for eur THEN expected status`(model: ResolveModel) {
        // Act
        val actual = useCase(model.summary, MoneyAccountCurrency.EUR)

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

    private fun provideEurTestModels() = listOf(
        ResolveModel(
            name = "eur: blocked",
            summary = summary(customerStatus = CustomerStatus.BLOCKED),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "eur: absent in summary",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.COMPLETED,
                hasEur = false,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "eur: not started while payment not completed",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.FAILED,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "eur: not started while payment completed",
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
            name = "eur: closed with not started account",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.COMPLETED,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "eur: unavailable",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                payment = PaymentAccount.Activation.Status.COMPLETED,
                eur = MoneyAccountEur.Activation.Status.UNAVAILABLE,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "eur: processing awaits kyc",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.REQUIRED,
                payment = PaymentAccount.Activation.Status.COMPLETED,
                eur = MoneyAccountEur.Activation.Status.PROCESSING,
                eurStep = MoneyAccountEur.Activation.Step.ISSUING,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "eur: processing issuing",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                eur = MoneyAccountEur.Activation.Status.PROCESSING,
                eurStep = MoneyAccountEur.Activation.Step.ISSUING,
                eurOrderId = ORDER_ID,
            ),
            expected = activating(),
        ),
        ResolveModel(
            name = "eur: awaiting deposit",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_DEPOSIT),
            expected = MoneyAccountStatusValue.Onboarding.Activating(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
                step = MoneyAccountStatusValue.Onboarding.Activating.Step.AWAITING_DEPOSIT,
            ),
        ),
        ResolveModel(
            name = "eur: awaiting additional kyc",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_KYC),
            expected = actionRequired(MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteAdditionalKyc),
        ),
        ResolveModel(
            name = "eur: awaiting terms acceptance",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE),
            expected = actionRequired(
                MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms(termsDocuments = emptyList()),
            ),
        ),
        ResolveModel(
            name = "eur: awaiting verification action",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_VERIFICATION_ACTION),
            expected = actionRequired(MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteVerification),
        ),
        ResolveModel(
            name = "eur: awaiting wallet signature",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE),
            expected = actionRequired(MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage),
        ),
        ResolveModel(
            name = "eur: awaiting terms acceptance without order",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE, orderId = null),
            expected = activating(),
        ),
        ResolveModel(
            name = "eur: failed moonpay rejected",
            summary = eurFailed(MoneyAccountEur.Activation.FailureReason.MOONPAY_REJECTED),
            expected = failed(MoneyAccountStatusValue.Onboarding.Failed.Reason.REJECTED),
        ),
        ResolveModel(
            name = "eur: failed expired",
            summary = eurFailed(MoneyAccountEur.Activation.FailureReason.EXPIRED),
            expected = failed(MoneyAccountStatusValue.Onboarding.Failed.Reason.EXPIRED),
        ),
        ResolveModel(
            name = "eur: failed technical",
            summary = eurFailed(MoneyAccountEur.Activation.FailureReason.TECHNICAL),
            expected = failed(MoneyAccountStatusValue.Onboarding.Failed.Reason.TECHNICAL),
        ),
        ResolveModel(
            name = "eur: failed unknown",
            summary = eurFailed(MoneyAccountEur.Activation.FailureReason.UNKNOWN),
            expected = failed(MoneyAccountStatusValue.Onboarding.Failed.Reason.UNKNOWN),
        ),
        ResolveModel(
            name = "eur: closed with failed account",
            summary = eurFailed(
                reason = MoneyAccountEur.Activation.FailureReason.TECHNICAL,
                customerStatus = CustomerStatus.FORMER,
            ),
            expected = MoneyAccountStatusValue.Empty,
        ),
        ResolveModel(
            name = "eur: completed requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                eur = MoneyAccountEur.Activation.Status.COMPLETED,
            ),
            expected = null,
        ),
        ResolveModel(
            name = "eur: closed with completed account requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = SummaryKycStatus.APPROVED,
                eur = MoneyAccountEur.Activation.Status.COMPLETED,
            ),
            expected = null,
        ),
        ResolveModel(
            name = "eur: deactivated requires full fetch",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = SummaryKycStatus.APPROVED,
                eur = MoneyAccountEur.Activation.Status.DEACTIVATED,
            ),
            expected = null,
        ),
    )

    private fun eurProcessing(step: MoneyAccountEur.Activation.Step, orderId: String? = ORDER_ID) = summary(
        customerStatus = CustomerStatus.ACTIVE,
        kycStatus = SummaryKycStatus.APPROVED,
        eur = MoneyAccountEur.Activation.Status.PROCESSING,
        eurStep = step,
        eurOrderId = orderId,
    )

    private fun eurFailed(
        reason: MoneyAccountEur.Activation.FailureReason,
        customerStatus: CustomerStatus = CustomerStatus.ACTIVE,
    ) = summary(
        customerStatus = customerStatus,
        kycStatus = SummaryKycStatus.APPROVED,
        eur = MoneyAccountEur.Activation.Status.FAILED,
        eurFailureReason = reason,
    )

    private fun activating() = MoneyAccountStatusValue.Onboarding.Activating(
        source = StatusSource.ACTUAL,
        customerId = CUSTOMER_ID,
        step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
    )

    private fun actionRequired(action: MoneyAccountStatusValue.Onboarding.ActionRequired.Action) =
        MoneyAccountStatusValue.Onboarding.ActionRequired(
            source = StatusSource.ACTUAL,
            customerId = CUSTOMER_ID,
            orderId = ORDER_ID,
            action = action,
        )

    private fun failed(reason: MoneyAccountStatusValue.Onboarding.Failed.Reason) =
        MoneyAccountStatusValue.Onboarding.Failed(
            source = StatusSource.ACTUAL,
            customerId = CUSTOMER_ID,
            reason = reason,
        )

    private fun summary(
        customerStatus: CustomerStatus = CustomerStatus.NEW,
        kycStatus: SummaryKycStatus = SummaryKycStatus.REQUIRED,
        payment: PaymentAccount.Activation.Status = PaymentAccount.Activation.Status.NOT_STARTED,
        paymentStep: PaymentAccount.Activation.Step? = null,
        banking: MoneyAccountUsd.Activation.Status = MoneyAccountUsd.Activation.Status.NOT_STARTED,
        bankingStep: MoneyAccountUsd.Activation.Step? = null,
        bankingFailureReason: MoneyAccountUsd.Activation.FailureReason? = null,
        hasEur: Boolean = true,
        eur: MoneyAccountEur.Activation.Status = MoneyAccountEur.Activation.Status.NOT_STARTED,
        eurStep: MoneyAccountEur.Activation.Step? = null,
        eurFailureReason: MoneyAccountEur.Activation.FailureReason? = null,
        eurOrderId: String? = null,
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
        moneyAccountEur = MoneyAccountEur(
            id = null,
            orderId = eurOrderId,
            activation = MoneyAccountEur.Activation(
                status = eur,
                step = eurStep,
                failureReason = eurFailureReason,
            ),
        ).takeIf { hasEur },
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
        const val ORDER_ID = "order_id"
    }
}