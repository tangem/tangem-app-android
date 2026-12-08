package com.tangem.data.tangempay.util

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.CustomerStatus
import com.tangem.domain.tangempay.model.CustomerSummary.KycStatus
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.spend.datasource.tangempay.models.response.CustomerSummaryResponse
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CustomerSummaryConverterTest {

    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()
    private val converter = CustomerSummaryConverter(moneyAccountFeatureToggles = moneyAccountFeatureToggles)

    @ParameterizedTest
    @ProvideTestModels
    fun convert(model: ConvertModel) {
        // Arrange
        every { moneyAccountFeatureToggles.isEurEnabled } returns model.isEurEnabled

        // Act
        val actual = converter.convert(model.response)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        ConvertModel(
            name = "all fields known -> mapped one to one",
            response = createResponse(),
            expected = createExpected(),
        ),
        ConvertModel(
            name = "lowercase values -> recognised",
            response = createResponse(
                customerStatus = "blocked",
                kycStatus = "in_progress",
                paymentActivation = activation(status = "processing", step = "awaiting_deposit"),
                bankingActivation = activation(status = "failed", step = "issuing", failureReason = "rain_rejected"),
            ),
            expected = createExpected(
                customerStatus = CustomerStatus.BLOCKED,
                kycStatus = KycStatus.IN_PROGRESS,
                paymentActivation = PaymentAccount.Activation(
                    status = PaymentAccount.Activation.Status.PROCESSING,
                    step = PaymentAccount.Activation.Step.AWAITING_DEPOSIT,
                    failureReason = null,
                ),
                bankingActivation = MoneyAccountUsd.Activation(
                    status = MoneyAccountUsd.Activation.Status.FAILED,
                    step = MoneyAccountUsd.Activation.Step.ISSUING,
                    failureReason = MoneyAccountUsd.Activation.FailureReason.RAIN_REJECTED,
                ),
            ),
        ),
        ConvertModel(
            name = "unrecognised values -> UNKNOWN",
            response = createResponse(
                customerStatus = "SUSPENDED",
                kycStatus = "ON_HOLD",
                paymentActivation = activation(status = "PAUSED", step = "SHIPPING", failureReason = "LIMITS"),
                bankingActivation = activation(status = "PAUSED", step = "SHIPPING", failureReason = "LIMITS"),
            ),
            expected = createExpected(
                customerStatus = CustomerStatus.UNKNOWN,
                kycStatus = KycStatus.UNKNOWN,
                paymentActivation = PaymentAccount.Activation(
                    status = PaymentAccount.Activation.Status.UNKNOWN,
                    step = PaymentAccount.Activation.Step.UNKNOWN,
                    failureReason = PaymentAccount.Activation.FailureReason.UNKNOWN,
                ),
                bankingActivation = MoneyAccountUsd.Activation(
                    status = MoneyAccountUsd.Activation.Status.UNKNOWN,
                    step = MoneyAccountUsd.Activation.Step.UNKNOWN,
                    failureReason = MoneyAccountUsd.Activation.FailureReason.UNKNOWN,
                ),
            ),
        ),
        ConvertModel(
            name = "values of the other product -> UNKNOWN",
            response = createResponse(
                paymentActivation = activation(status = "DEACTIVATED"),
                bankingActivation = activation(
                    status = "FAILED",
                    step = "AWAITING_DEPOSIT",
                    failureReason = "DEPOSIT_TIMEOUT",
                ),
            ),
            expected = createExpected(
                paymentActivation = PaymentAccount.Activation(
                    status = PaymentAccount.Activation.Status.UNKNOWN,
                    step = null,
                    failureReason = null,
                ),
                bankingActivation = MoneyAccountUsd.Activation(
                    status = MoneyAccountUsd.Activation.Status.FAILED,
                    step = MoneyAccountUsd.Activation.Step.AWAITING_DEPOSIT,
                    failureReason = MoneyAccountUsd.Activation.FailureReason.UNKNOWN,
                ),
            ),
        ),
        ConvertModel(
            name = "eur toggle off -> eur account skipped",
            isEurEnabled = false,
            response = createResponse(
                bankingAccountEur = bankingAccountEur(
                    activation = activation(status = "PROCESSING", step = "AWAITING_TERMS_ACCEPTANCE"),
                ),
            ),
            expected = createExpected(moneyAccountEur = null),
        ),
        ConvertModel(
            name = "eur toggle on and no eur account -> null",
            response = createResponse(bankingAccountEur = null),
            expected = createExpected(moneyAccountEur = null),
        ),
        ConvertModel(
            name = "eur awaiting wallet signature -> mapped with order id",
            response = createResponse(
                bankingAccountEur = bankingAccountEur(
                    id = EUR_ACCOUNT_ID,
                    orderId = EUR_ORDER_ID,
                    activation = activation(status = "PROCESSING", step = "AWAITING_WALLET_SIGNATURE"),
                ),
            ),
            expected = createExpected(
                moneyAccountEur = MoneyAccountEur(
                    id = EUR_ACCOUNT_ID,
                    orderId = EUR_ORDER_ID,
                    activation = MoneyAccountEur.Activation(
                        status = MoneyAccountEur.Activation.Status.PROCESSING,
                        step = MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE,
                        failureReason = null,
                    ),
                ),
            ),
        ),
        ConvertModel(
            name = "eur awaiting deposit -> mapped",
            response = createResponse(
                bankingAccountEur = bankingAccountEur(
                    id = EUR_ACCOUNT_ID,
                    orderId = EUR_ORDER_ID,
                    activation = activation(status = "PROCESSING", step = "AWAITING_DEPOSIT"),
                ),
            ),
            expected = createExpected(
                moneyAccountEur = MoneyAccountEur(
                    id = EUR_ACCOUNT_ID,
                    orderId = EUR_ORDER_ID,
                    activation = MoneyAccountEur.Activation(
                        status = MoneyAccountEur.Activation.Status.PROCESSING,
                        step = MoneyAccountEur.Activation.Step.AWAITING_DEPOSIT,
                        failureReason = null,
                    ),
                ),
            ),
        ),
        ConvertModel(
            name = "eur awaiting kyc -> mapped",
            response = createResponse(
                bankingAccountEur = bankingAccountEur(
                    orderId = EUR_ORDER_ID,
                    activation = activation(status = "PROCESSING", step = "AWAITING_KYC"),
                ),
            ),
            expected = createExpected(
                moneyAccountEur = MoneyAccountEur(
                    id = null,
                    orderId = EUR_ORDER_ID,
                    activation = MoneyAccountEur.Activation(
                        status = MoneyAccountEur.Activation.Status.PROCESSING,
                        step = MoneyAccountEur.Activation.Step.AWAITING_KYC,
                        failureReason = null,
                    ),
                ),
            ),
        ),
        ConvertModel(
            name = "eur failed by expiry -> mapped",
            response = createResponse(
                bankingAccountEur = bankingAccountEur(
                    orderId = EUR_ORDER_ID,
                    activation = activation(status = "FAILED", step = "AWAITING_TERMS_ACCEPTANCE", failureReason = "EXPIRED"),
                ),
            ),
            expected = createExpected(
                moneyAccountEur = MoneyAccountEur(
                    id = null,
                    orderId = EUR_ORDER_ID,
                    activation = MoneyAccountEur.Activation(
                        status = MoneyAccountEur.Activation.Status.FAILED,
                        step = MoneyAccountEur.Activation.Step.AWAITING_TERMS_ACCEPTANCE,
                        failureReason = MoneyAccountEur.Activation.FailureReason.EXPIRED,
                    ),
                ),
            ),
        ),
        ConvertModel(
            name = "eur unrecognised values -> UNKNOWN",
            response = createResponse(
                bankingAccountEur = bankingAccountEur(
                    activation = activation(status = "PAUSED", step = "AWAITING_FUNDS", failureReason = "RAIN_REJECTED"),
                ),
            ),
            expected = createExpected(
                moneyAccountEur = MoneyAccountEur(
                    id = null,
                    orderId = null,
                    activation = MoneyAccountEur.Activation(
                        status = MoneyAccountEur.Activation.Status.UNKNOWN,
                        step = MoneyAccountEur.Activation.Step.UNKNOWN,
                        failureReason = MoneyAccountEur.Activation.FailureReason.UNKNOWN,
                    ),
                ),
            ),
        ),
        ConvertModel(
            name = "no account ids and no step -> nulls kept",
            response = createResponse(
                paymentAccountId = null,
                bankingAccountId = null,
                paymentActivation = activation(status = "NOT_STARTED"),
                bankingActivation = activation(status = "DEACTIVATED"),
            ),
            expected = createExpected(
                paymentAccountId = null,
                bankingAccountId = null,
                paymentActivation = PaymentAccount.Activation(
                    status = PaymentAccount.Activation.Status.NOT_STARTED,
                    step = null,
                    failureReason = null,
                ),
                bankingActivation = MoneyAccountUsd.Activation(
                    status = MoneyAccountUsd.Activation.Status.DEACTIVATED,
                    step = null,
                    failureReason = null,
                ),
            ),
        ),
    )

    data class ConvertModel(
        val name: String,
        val response: CustomerSummaryResponse.Result,
        val expected: CustomerSummary,
        val isEurEnabled: Boolean = true,
    ) {
        override fun toString(): String = name
    }

    private fun activation(status: String, step: String? = null, failureReason: String? = null) =
        CustomerSummaryResponse.Activation(status = status, step = step, failureReason = failureReason)

    private fun createResponse(
        customerStatus: String = "ACTIVE",
        kycStatus: String = "APPROVED",
        paymentAccountId: String? = PAYMENT_ACCOUNT_ID,
        bankingAccountId: String? = BANKING_ACCOUNT_ID,
        paymentActivation: CustomerSummaryResponse.Activation = activation(status = "COMPLETED"),
        bankingActivation: CustomerSummaryResponse.Activation = activation(status = "PROCESSING", step = "ISSUING"),
        bankingAccountEur: CustomerSummaryResponse.BankingAccountEur? = bankingAccountEur(),
    ) = CustomerSummaryResponse.Result(
        customerId = CUSTOMER_ID,
        customerStatus = customerStatus,
        isHidden = true,
        kycStatus = kycStatus,
        paymentAccount = CustomerSummaryResponse.PaymentAccount(
            id = paymentAccountId,
            activation = paymentActivation,
            cards = CustomerSummaryResponse.Cards(active = 1, frozen = 2, pending = 3),
        ),
        bankingAccount = CustomerSummaryResponse.BankingAccountUsd(
            id = bankingAccountId,
            activation = bankingActivation,
        ),
        bankingAccountEur = bankingAccountEur,
    )

    private fun bankingAccountEur(
        id: String? = null,
        orderId: String? = null,
        activation: CustomerSummaryResponse.Activation = activation(status = "NOT_STARTED"),
    ) = CustomerSummaryResponse.BankingAccountEur(id = id, orderId = orderId, activation = activation)

    private fun createExpected(
        customerStatus: CustomerStatus = CustomerStatus.ACTIVE,
        kycStatus: KycStatus = KycStatus.APPROVED,
        paymentAccountId: String? = PAYMENT_ACCOUNT_ID,
        bankingAccountId: String? = BANKING_ACCOUNT_ID,
        paymentActivation: PaymentAccount.Activation = PaymentAccount.Activation(
            status = PaymentAccount.Activation.Status.COMPLETED,
            step = null,
            failureReason = null,
        ),
        bankingActivation: MoneyAccountUsd.Activation = MoneyAccountUsd.Activation(
            status = MoneyAccountUsd.Activation.Status.PROCESSING,
            step = MoneyAccountUsd.Activation.Step.ISSUING,
            failureReason = null,
        ),
        moneyAccountEur: MoneyAccountEur? = MoneyAccountEur(
            id = null,
            orderId = null,
            activation = MoneyAccountEur.Activation(
                status = MoneyAccountEur.Activation.Status.NOT_STARTED,
                step = null,
                failureReason = null,
            ),
        ),
    ) = CustomerSummary(
        customerId = CUSTOMER_ID,
        customerStatus = customerStatus,
        isHidden = true,
        kycStatus = kycStatus,
        paymentAccount = PaymentAccount(
            id = paymentAccountId,
            activation = paymentActivation,
            cards = CustomerSummary.Cards(active = 1, frozen = 2, pending = 3),
        ),
        moneyAccountUsd = MoneyAccountUsd(
            id = bankingAccountId,
            activation = bankingActivation,
        ),
        moneyAccountEur = moneyAccountEur,
    )

    private companion object {
        const val CUSTOMER_ID = "e363b338-6a30-4dff-95b7-ebd6188eb57b"
        const val PAYMENT_ACCOUNT_ID = "payment-account-id"
        const val BANKING_ACCOUNT_ID = "banking-account-id"
        const val EUR_ACCOUNT_ID = "eur-account-id"
        const val EUR_ORDER_ID = "eur-order-id"
    }
}