package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.MoneyAccountStatusValue.Onboarding.ActionRequired.TermsDocument
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.CustomerStatus
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.LocallyCompletedOrderStepsStore
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.domain.tangempay.model.CustomerSummary.KycStatus as SummaryKycStatus

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ResolveMoneyAccountStatusFromSummaryUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val locallyCompletedOrderStepsStore = InMemoryLocallyCompletedOrderStepsStore()

    private val useCase = ResolveMoneyAccountStatusFromSummaryUseCase(
        orderRepository = orderRepository,
        locallyCompletedOrderStepsStore = locallyCompletedOrderStepsStore,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(orderRepository)
        locallyCompletedOrderStepsStore.clear()
        coEvery { orderRepository.getOrder(USER_WALLET_ID, ORDER_ID) } returns
            moonpayOrder(documents = ORDER_DOCUMENTS, verificationUrl = VERIFICATION_URL).right()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN summary WHEN invoke for usd THEN expected status`(model: ResolveModel) = runTest {
        // Act
        val actual = useCase(USER_WALLET_ID, model.summary, MoneyAccountCurrency.USD)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideEurTestModels")
    fun `GIVEN summary WHEN invoke for eur THEN expected status`(model: ResolveModel) = runTest {
        // Act
        val actual = useCase(USER_WALLET_ID, model.summary, MoneyAccountCurrency.EUR)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideOrderFailureModels")
    fun `GIVEN awaiting terms and order without terms documents WHEN invoke for eur THEN unavailable`(
        model: OrderFailureModel,
    ) = runTest {
        // Arrange
        coEvery { orderRepository.getOrder(USER_WALLET_ID, ORDER_ID) } returns model.order

        // Act
        val actual = useCase(
            USER_WALLET_ID,
            eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE),
            MoneyAccountCurrency.EUR,
        )

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountStatusValue.Error.Unavailable)
    }

    @ParameterizedTest
    @MethodSource("provideVerificationOrderFailureModels")
    fun `GIVEN awaiting verification and order without verification url WHEN invoke for eur THEN unavailable`(
        model: OrderFailureModel,
    ) = runTest {
        // Arrange
        coEvery { orderRepository.getOrder(USER_WALLET_ID, ORDER_ID) } returns model.order

        // Act
        val actual = useCase(
            USER_WALLET_ID,
            eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_VERIFICATION_ACTION),
            MoneyAccountCurrency.EUR,
        )

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountStatusValue.Error.Unavailable)
    }

    @ParameterizedTest
    @MethodSource("provideNonOrderEurSteps")
    fun `GIVEN eur step not backed by order details WHEN invoke for eur THEN order not requested`(
        step: MoneyAccountEur.Activation.Step,
    ) = runTest {
        // Act
        useCase(USER_WALLET_ID, eurProcessing(step), MoneyAccountCurrency.EUR)

        // Assert
        coVerify(exactly = 0) { orderRepository.getOrder(any(), any()) }
    }

    @Test
    fun `GIVEN terms accepted for order WHEN invoke for eur with awaiting terms THEN verification`() = runTest {
        // Arrange
        locallyCompletedOrderStepsStore.markCompleted(ORDER_ID, TERMS_STEP)

        // Act
        val actual = useCase(
            USER_WALLET_ID,
            eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE),
            MoneyAccountCurrency.EUR,
        )

        // Assert
        assertThat(actual).isEqualTo(verification())
        coVerify(exactly = 0) { orderRepository.getOrder(any(), any()) }
    }

    @Test
    fun `GIVEN terms accepted for another order WHEN invoke for eur with awaiting terms THEN terms required`() =
        runTest {
            // Arrange
            locallyCompletedOrderStepsStore.markCompleted(ANOTHER_ORDER_ID, TERMS_STEP)

            // Act
            val actual = useCase(
                USER_WALLET_ID,
                eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE),
                MoneyAccountCurrency.EUR,
            )

            // Assert
            assertThat(actual).isEqualTo(actionRequired(EXPECTED_ACCEPT_TERMS))
        }

    @Test
    fun `GIVEN terms accepted and order moved to next step WHEN awaiting terms again THEN terms required`() =
        runTest {
            // Arrange
            locallyCompletedOrderStepsStore.markCompleted(ORDER_ID, TERMS_STEP)
            useCase(
                USER_WALLET_ID,
                eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_VERIFICATION_ACTION),
                MoneyAccountCurrency.EUR,
            )

            // Act
            val actual = useCase(
                USER_WALLET_ID,
                eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE),
                MoneyAccountCurrency.EUR,
            )

            // Assert
            assertThat(actual).isEqualTo(actionRequired(EXPECTED_ACCEPT_TERMS))
        }

    @Test
    fun `GIVEN signature sent for order WHEN invoke for eur with awaiting signature THEN activating`() = runTest {
        // Arrange
        locallyCompletedOrderStepsStore.markCompleted(ORDER_ID, SIGNATURE_STEP)

        // Act
        val actual = useCase(
            USER_WALLET_ID,
            eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE, accountId = EUR_ACCOUNT_ID),
            MoneyAccountCurrency.EUR,
        )

        // Assert
        assertThat(actual).isEqualTo(activating())
    }

    @Test
    fun `GIVEN signature sent and order moved to next step WHEN awaiting signature again THEN signature required`() =
        runTest {
            // Arrange
            locallyCompletedOrderStepsStore.markCompleted(ORDER_ID, SIGNATURE_STEP)
            useCase(
                USER_WALLET_ID,
                eurProcessing(MoneyAccountEur.Activation.Step.ISSUING, accountId = EUR_ACCOUNT_ID),
                MoneyAccountCurrency.EUR,
            )

            // Act
            val actual = useCase(
                USER_WALLET_ID,
                eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE, accountId = EUR_ACCOUNT_ID),
                MoneyAccountCurrency.EUR,
            )

            // Assert
            assertThat(actual).isEqualTo(
                actionRequired(MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage),
            )
        }

    @Test
    fun `GIVEN terms accepted for order WHEN invoke for eur with awaiting signature THEN signature required`() =
        runTest {
            // Arrange
            locallyCompletedOrderStepsStore.markCompleted(ORDER_ID, TERMS_STEP)

            // Act
            val actual = useCase(
                USER_WALLET_ID,
                eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE, accountId = EUR_ACCOUNT_ID),
                MoneyAccountCurrency.EUR,
            )

            // Assert
            assertThat(actual).isEqualTo(
                actionRequired(MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage),
            )
        }

    private fun provideOrderFailureModels() = listOf(
        OrderFailureModel(name = "order request failed", order = TangemPayApiError.ServerUnavailable.left()),
        OrderFailureModel(
            name = "order without documents",
            order = moonpayOrder(documents = emptyList(), verificationUrl = VERIFICATION_URL).right(),
        ),
        OrderFailureModel(
            name = "order of another type",
            order = order(details = OrderDetails.Withdrawal(chainId = 1, transactionHash = null)).right(),
        ),
    )

    private fun provideVerificationOrderFailureModels() = listOf(
        OrderFailureModel(name = "order request failed", order = TangemPayApiError.ServerUnavailable.left()),
        OrderFailureModel(
            name = "order without verification url",
            order = moonpayOrder(documents = ORDER_DOCUMENTS, verificationUrl = null).right(),
        ),
        OrderFailureModel(
            name = "order with blank verification url",
            order = moonpayOrder(documents = ORDER_DOCUMENTS, verificationUrl = " ").right(),
        ),
        OrderFailureModel(
            name = "order of another type",
            order = order(details = OrderDetails.Withdrawal(chainId = 1, transactionHash = null)).right(),
        ),
    )

    private fun provideNonOrderEurSteps() = MoneyAccountEur.Activation.Step.entries
        .filter { it != MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE }
        .filter { it != MoneyAccountEur.Activation.Step.AWAITING_VERIFICATION_ACTION }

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
            name = "eur: processing issuing before account created",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.ISSUING),
            expected = verification(),
        ),
        ResolveModel(
            name = "eur: processing issuing after account created",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.ISSUING, accountId = EUR_ACCOUNT_ID),
            expected = activating(),
        ),
        ResolveModel(
            name = "eur: processing issuing without order before account created",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.ISSUING, orderId = null),
            expected = verification(),
        ),
        ResolveModel(
            name = "eur: processing issuing without order after account created",
            summary = eurProcessing(
                step = MoneyAccountEur.Activation.Step.ISSUING,
                orderId = null,
                accountId = EUR_ACCOUNT_ID,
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
                MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms(
                    termsDocuments = listOf(
                        TermsDocument(id = "doc-1", displayName = "Terms and Conditions", url = "https://e.com/terms"),
                        TermsDocument(id = "doc-2", displayName = "Privacy Policy", url = "https://e.com/privacy"),
                    ),
                ),
            ),
        ),
        ResolveModel(
            name = "eur: awaiting verification action",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_VERIFICATION_ACTION),
            expected = actionRequired(
                MoneyAccountStatusValue.Onboarding.ActionRequired.Action.CompleteVerification(
                    verificationUrl = VERIFICATION_URL,
                ),
            ),
        ),
        ResolveModel(
            name = "eur: awaiting wallet signature",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE),
            expected = actionRequired(MoneyAccountStatusValue.Onboarding.ActionRequired.Action.SignWalletMessage),
        ),
        ResolveModel(
            name = "eur: awaiting terms acceptance without order",
            summary = eurProcessing(MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE, orderId = null),
            expected = verification(),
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

    private fun eurProcessing(
        step: MoneyAccountEur.Activation.Step,
        orderId: String? = ORDER_ID,
        accountId: String? = null,
    ) = summary(
        customerStatus = CustomerStatus.ACTIVE,
        kycStatus = SummaryKycStatus.APPROVED,
        eur = MoneyAccountEur.Activation.Status.PROCESSING,
        eurStep = step,
        eurOrderId = orderId,
        eurId = accountId,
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

    private fun verification() = MoneyAccountStatusValue.Onboarding.Activating(
        source = StatusSource.ACTUAL,
        customerId = CUSTOMER_ID,
        step = MoneyAccountStatusValue.Onboarding.Activating.Step.VERIFICATION,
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
        eurId: String? = null,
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
            id = eurId,
            orderId = eurOrderId,
            activation = MoneyAccountEur.Activation(
                status = eur,
                step = eurStep,
                failureReason = eurFailureReason,
            ),
        ).takeIf { hasEur },
    )

    private fun moonpayOrder(
        documents: List<OrderDetails.AccountIssueBankingMoonpay.TermsDocument>,
        verificationUrl: String?,
    ) = order(
        details = OrderDetails.AccountIssueBankingMoonpay(
            specificationName = "spec",
            depositAddress = "address",
            productInstanceId = null,
            paymentAccountId = null,
            termsDocuments = documents,
            verificationUrl = verificationUrl,
        ),
    )

    private fun order(details: OrderDetails) = TangemPayOrder(
        id = ORDER_ID,
        status = TangemPayOrder.Status.PROCESSING,
        step = OrderStep.AWAITING_TERMS_ACCEPTANCE,
        details = details,
    )

    private class InMemoryLocallyCompletedOrderStepsStore : LocallyCompletedOrderStepsStore {

        private val entries = mutableSetOf<Pair<String, MoneyAccountEurActivationState.Issuing.Step>>()

        override suspend fun markCompleted(orderId: String, step: MoneyAccountEurActivationState.Issuing.Step) {
            entries.add(orderId to step)
        }

        override suspend fun isCompleted(
            orderId: String,
            step: MoneyAccountEurActivationState.Issuing.Step,
        ): Boolean = (orderId to step) in entries

        override suspend fun reset(orderId: String) {
            entries.removeAll { it.first == orderId }
        }

        fun clear() {
            entries.clear()
        }
    }

    data class OrderFailureModel(
        val name: String,
        val order: Either<TangemPayApiError, TangemPayOrder>,
    ) {
        override fun toString(): String = name
    }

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
        const val ANOTHER_ORDER_ID = "another_order_id"
        val TERMS_STEP = MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE
        val SIGNATURE_STEP = MoneyAccountEurActivationState.Issuing.Step.AWAITING_WALLET_SIGNATURE
        const val EUR_ACCOUNT_ID = "eur_account_id"
        const val VERIFICATION_URL = "https://www.moonpay.com/verify"
        val USER_WALLET_ID = UserWalletId(stringValue = "0123456789ABCDEF")
        val EXPECTED_ACCEPT_TERMS = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms(
            termsDocuments = listOf(
                TermsDocument(id = "doc-1", displayName = "Terms and Conditions", url = "https://e.com/terms"),
                TermsDocument(id = "doc-2", displayName = "Privacy Policy", url = "https://e.com/privacy"),
            ),
        )
        val ORDER_DOCUMENTS = listOf(
            OrderDetails.AccountIssueBankingMoonpay.TermsDocument(
                id = "doc-1",
                displayName = "Terms and Conditions",
                url = "https://e.com/terms",
            ),
            OrderDetails.AccountIssueBankingMoonpay.TermsDocument(
                id = "doc-2",
                displayName = "Privacy Policy",
                url = "https://e.com/privacy",
            ),
        )
    }
}