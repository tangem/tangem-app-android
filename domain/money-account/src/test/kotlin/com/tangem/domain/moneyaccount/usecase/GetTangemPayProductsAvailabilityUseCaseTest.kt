package com.tangem.domain.moneyaccount.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_DERIVATION_PATH
import com.tangem.domain.moneyaccount.derivation.MONEY_ACCOUNT_EUR_DERIVATION_PATH
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase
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

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetTangemPayProductsAvailabilityUseCaseTest {

    private val isMoneyAccountPathOccupiedUseCase: IsMoneyAccountPathOccupiedUseCase = mockk()
    private val getCustomerSummaryUseCase: GetCustomerSummaryUseCase = mockk()
    private val userWalletId: UserWalletId = mockk()

    private val useCase = GetTangemPayProductsAvailabilityUseCase(
        isMoneyAccountPathOccupiedUseCase = isMoneyAccountPathOccupiedUseCase,
        getCustomerSummaryUseCase = getCustomerSummaryUseCase,
    )

    private val allProducts = TangemPayProduct.entries.toSet()

    @BeforeEach
    fun setup() {
        clearMocks(isMoneyAccountPathOccupiedUseCase, getCustomerSummaryUseCase)
        coEvery { getCustomerSummaryUseCase(userWalletId) } returns summary().right()
        coEvery { isMoneyAccountPathOccupiedUseCase(userWalletId, any()) } returns false
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN account activation status WHEN invoke THEN product availability matches status`(
        model: StatusModel,
    ) = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(userWalletId) } returns
            summary(
                moneyStatus = model.moneyStatus,
                paymentStatus = model.paymentStatus,
                eurStatus = model.eurStatus,
            ).right()

        // Act
        val result = useCase(userWalletId)

        // Assert
        assertThat(result).isEqualTo(model.expected.right())
    }

    private fun provideTestModels(): List<StatusModel> {
        val activatableMoneyStatuses = setOf(
            MoneyAccountUsd.Activation.Status.NOT_STARTED,
            MoneyAccountUsd.Activation.Status.FAILED,
        )
        val activatablePaymentStatuses = setOf(
            PaymentAccount.Activation.Status.NOT_STARTED,
            PaymentAccount.Activation.Status.FAILED,
        )
        val activatableEurStatuses = setOf(
            MoneyAccountEur.Activation.Status.NOT_STARTED,
            MoneyAccountEur.Activation.Status.FAILED,
        )
        val moneyModels = MoneyAccountUsd.Activation.Status.entries.map { status ->
            StatusModel(
                moneyStatus = status,
                paymentStatus = PaymentAccount.Activation.Status.NOT_STARTED,
                eurStatus = MoneyAccountEur.Activation.Status.NOT_STARTED,
                expected = if (status in activatableMoneyStatuses) {
                    allProducts
                } else {
                    allProducts - TangemPayProduct.BANKING_ACCOUNT
                },
            )
        }
        val paymentModels = PaymentAccount.Activation.Status.entries.map { status ->
            StatusModel(
                moneyStatus = MoneyAccountUsd.Activation.Status.NOT_STARTED,
                paymentStatus = status,
                eurStatus = MoneyAccountEur.Activation.Status.NOT_STARTED,
                expected = if (status in activatablePaymentStatuses) {
                    allProducts
                } else {
                    allProducts - TangemPayProduct.PAYMENT_ACCOUNT
                },
            )
        }
        val eurModels = MoneyAccountEur.Activation.Status.entries.map { status ->
            StatusModel(
                moneyStatus = MoneyAccountUsd.Activation.Status.NOT_STARTED,
                paymentStatus = PaymentAccount.Activation.Status.NOT_STARTED,
                eurStatus = status,
                expected = if (status in activatableEurStatuses) {
                    allProducts
                } else {
                    allProducts - TangemPayProduct.BANKING_ACCOUNT_EUR
                },
            )
        }
        return moneyModels + paymentModels + eurModels
    }

    @Test
    fun `GIVEN money account path occupied WHEN invoke THEN banking account is excluded`() = runTest {
        // Arrange
        coEvery { isMoneyAccountPathOccupiedUseCase(userWalletId, MONEY_ACCOUNT_DERIVATION_PATH) } returns true

        // Act
        val result = useCase(userWalletId)

        // Assert
        assertThat(result).isEqualTo(
            setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT_EUR).right(),
        )
    }

    @Test
    fun `GIVEN eur money account path occupied WHEN invoke THEN eur banking account is excluded`() = runTest {
        // Arrange
        coEvery { isMoneyAccountPathOccupiedUseCase(userWalletId, MONEY_ACCOUNT_EUR_DERIVATION_PATH) } returns true

        // Act
        val result = useCase(userWalletId)

        // Assert
        assertThat(result).isEqualTo(
            setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT).right(),
        )
    }

    @Test
    fun `GIVEN money account completed WHEN invoke THEN path is not checked`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(userWalletId) } returns
            summary(moneyStatus = MoneyAccountUsd.Activation.Status.COMPLETED).right()

        // Act
        useCase(userWalletId)

        // Assert
        coVerify(exactly = 0) { isMoneyAccountPathOccupiedUseCase(any(), MONEY_ACCOUNT_DERIVATION_PATH) }
    }

    @Test
    fun `GIVEN eur money account completed WHEN invoke THEN eur path is not checked`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(userWalletId) } returns
            summary(eurStatus = MoneyAccountEur.Activation.Status.COMPLETED).right()

        // Act
        useCase(userWalletId)

        // Assert
        coVerify(exactly = 0) { isMoneyAccountPathOccupiedUseCase(any(), MONEY_ACCOUNT_EUR_DERIVATION_PATH) }
    }

    @Test
    fun `GIVEN no eur account in summary WHEN invoke THEN eur banking account is excluded`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(userWalletId) } returns summary().copy(moneyAccountEur = null).right()

        // Act
        val result = useCase(userWalletId)

        // Assert
        assertThat(result).isEqualTo(
            setOf(TangemPayProduct.PAYMENT_ACCOUNT, TangemPayProduct.BANKING_ACCOUNT).right(),
        )
        coVerify(exactly = 0) { isMoneyAccountPathOccupiedUseCase(any(), MONEY_ACCOUNT_EUR_DERIVATION_PATH) }
    }

    @Test
    fun `GIVEN all accounts completed WHEN invoke THEN no products returned`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(userWalletId) } returns summary(
            moneyStatus = MoneyAccountUsd.Activation.Status.COMPLETED,
            paymentStatus = PaymentAccount.Activation.Status.COMPLETED,
            eurStatus = MoneyAccountEur.Activation.Status.COMPLETED,
        ).right()

        // Act
        val result = useCase(userWalletId)

        // Assert
        assertThat(result).isEqualTo(emptySet<TangemPayProduct>().right())
    }

    @Test
    fun `GIVEN customer summary fails WHEN invoke THEN returns error`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(userWalletId) } returns TangemPayApiError.Unspecified.left()

        // Act
        val result = useCase(userWalletId)

        // Assert
        assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
        coVerify(exactly = 0) { isMoneyAccountPathOccupiedUseCase(any(), any()) }
    }

    private fun summary(
        moneyStatus: MoneyAccountUsd.Activation.Status = MoneyAccountUsd.Activation.Status.NOT_STARTED,
        paymentStatus: PaymentAccount.Activation.Status = PaymentAccount.Activation.Status.NOT_STARTED,
        eurStatus: MoneyAccountEur.Activation.Status = MoneyAccountEur.Activation.Status.NOT_STARTED,
    ) = CustomerSummary(
        customerId = "customer_id",
        customerStatus = CustomerSummary.CustomerStatus.ACTIVE,
        isHidden = false,
        kycStatus = CustomerSummary.KycStatus.APPROVED,
        paymentAccount = PaymentAccount(
            id = null,
            activation = PaymentAccount.Activation(status = paymentStatus, step = null, failureReason = null),
            cards = CustomerSummary.Cards(active = 0, frozen = 0, pending = 0),
        ),
        moneyAccountUsd = MoneyAccountUsd(
            id = null,
            activation = MoneyAccountUsd.Activation(status = moneyStatus, step = null, failureReason = null),
        ),
        moneyAccountEur = MoneyAccountEur(
            id = null,
            orderId = null,
            activation = MoneyAccountEur.Activation(
                status = eurStatus,
                step = null,
                failureReason = null,
            ),
        ),
    )

    data class StatusModel(
        val moneyStatus: MoneyAccountUsd.Activation.Status,
        val paymentStatus: PaymentAccount.Activation.Status,
        val eurStatus: MoneyAccountEur.Activation.Status,
        val expected: Set<TangemPayProduct>,
    ) {
        override fun toString(): String = "money=$moneyStatus, payment=$paymentStatus, eur=$eurStatus"
    }
}