package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.TangemPayCustomerTariffPlan
import com.tangem.domain.models.account.TangemPayTariffPlan
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.model.IssueMoneyAccountError
import com.tangem.domain.moneyaccount.model.MoneyAccountActivationError
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.ActivationResult
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.MoneyAccountActivationState
import com.tangem.domain.tangempay.model.MoneyAccountDepositCredentials
import com.tangem.domain.tangempay.model.MoneyAccountEurActivationState
import com.tangem.domain.tangempay.model.PaymentAccountActivationState
import com.tangem.domain.tangempay.model.TangemPayCustomerState
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.time.Duration.Companion.minutes

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class IssueMoneyAccountUseCaseTest {

    private val activateMoneyAccountUseCase: ActivateMoneyAccountUseCase = mockk()
    private val orderRepository: TangemPayOrderRepository = mockk()
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase = mockk()
    private val onboardingRepository: OnboardingRepository = mockk()
    private val analytics: AnalyticsEventHandler = mockk()
    private val sentEvents = mutableListOf<AnalyticsEvent>()

    private val useCase = IssueMoneyAccountUseCase(
        activateMoneyAccountUseCase = activateMoneyAccountUseCase,
        orderRepository = orderRepository,
        pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
        onboardingRepository = onboardingRepository,
        analytics = analytics,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(activateMoneyAccountUseCase, orderRepository, pollTangemPayAccountStatusesUseCase)
        clearMocks(onboardingRepository, analytics)
        sentEvents.clear()
        every { pollTangemPayAccountStatusesUseCase(any()) } returns emptyFlow()
        every { onboardingRepository.getSavedCustomerInfo(USER_WALLET_ID) } returns customerInfo()
        every { analytics.send(capture(sentEvents)) } just Runs
    }

    @ParameterizedTest
    @MethodSource("provideCurrencyModels")
    fun `GIVEN activation succeeds WHEN invoke THEN currency order is created and status polling started`(
        model: CurrencyModel,
    ) = runTest {
        // Arrange
        coEvery { activateMoneyAccountUseCase(USER_WALLET_ID, model.currency) } returns CREDENTIALS.right()
        coEvery { orderRepository.createOrder(USER_WALLET_ID, any(), any()) } returns mockk<TangemPayOrder>().right()

        // Act
        val actual = useCase(USER_WALLET_ID, model.currency)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 1) {
            orderRepository.createOrder(
                userWalletId = USER_WALLET_ID,
                request = model.expectedRequest,
                idempotencyKey = any(),
            )
        }
        verify(exactly = 1) { pollTangemPayAccountStatusesUseCase(USER_WALLET_ID) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN activation fails WHEN invoke THEN mapped error and no order created`(model: ActivationErrorModel) =
        runTest {
            // Arrange
            coEvery { activateMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD) } returns model.activationError.left()

            // Act
            val actual = useCase(USER_WALLET_ID, MoneyAccountCurrency.USD)

            // Assert
            assertThat(actual).isEqualTo(model.expected.left())
            coVerify(exactly = 0) { orderRepository.createOrder(any(), any(), any()) }
        }

    @Test
    fun `GIVEN order creation fails WHEN invoke THEN failed`() = runTest {
        // Arrange
        coEvery { activateMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD) } returns CREDENTIALS.right()
        coEvery {
            orderRepository.createOrder(USER_WALLET_ID, any(), any())
        } returns TangemPayApiError.Unspecified.left()

        // Act
        val actual: Either<IssueMoneyAccountError, Unit> = useCase(USER_WALLET_ID, MoneyAccountCurrency.USD)

        // Assert
        assertThat(actual).isEqualTo(IssueMoneyAccountError.Failed.left())
        verify(exactly = 0) { pollTangemPayAccountStatusesUseCase(any()) }
    }

    @Test
    fun `GIVEN eur account issued WHEN account becomes active THEN eur activation finished sent`() = runTest {
        // Arrange
        coEvery { activateMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.EUR) } returns CREDENTIALS.right()
        coEvery { orderRepository.createOrder(USER_WALLET_ID, any(), any()) } returns mockk<TangemPayOrder>().right()
        every { pollTangemPayAccountStatusesUseCase(USER_WALLET_ID) } returns flow {
            emit(eurAccount(EUR_ISSUING))
            delay(3.minutes)
            emit(eurAccount(MoneyAccountEurActivationState.Completed))
        }
        val useCase = createUseCase()

        // Act
        useCase(USER_WALLET_ID, MoneyAccountCurrency.EUR)
        advanceUntilIdle()

        // Assert
        assertThat(sentEvents).containsExactly(
            TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                result = ActivationResult.ACTIVE,
                failureReason = null,
                sinceOrder = 3.minutes,
                plan = PLAN,
                isEurAccount = true,
            ),
        )
    }

    @Test
    fun `GIVEN eur account still issuing WHEN polling ends THEN eur polling stopped sent`() = runTest {
        // Arrange
        coEvery { activateMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.EUR) } returns CREDENTIALS.right()
        coEvery { orderRepository.createOrder(USER_WALLET_ID, any(), any()) } returns mockk<TangemPayOrder>().right()
        every { pollTangemPayAccountStatusesUseCase(USER_WALLET_ID) } returns flow {
            delay(15.minutes)
            emit(eurAccount(EUR_ISSUING))
        }
        val useCase = createUseCase()

        // Act
        useCase(USER_WALLET_ID, MoneyAccountCurrency.EUR)
        advanceUntilIdle()

        // Assert
        assertThat(sentEvents).containsExactly(
            TangemPayAnalyticsEvents.ProductActivationFinished(
                product = TangemPayAnalyticsEvents.Product.ACCOUNT,
                result = ActivationResult.POLLING_STOPPED,
                failureReason = null,
                sinceOrder = 15.minutes,
                plan = PLAN,
                isEurAccount = true,
            ),
        )
    }

    @Test
    fun `GIVEN usd account issued WHEN account becomes active THEN no activation event sent`() = runTest {
        // Arrange
        coEvery { activateMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD) } returns CREDENTIALS.right()
        coEvery { orderRepository.createOrder(USER_WALLET_ID, any(), any()) } returns mockk<TangemPayOrder>().right()
        every { pollTangemPayAccountStatusesUseCase(USER_WALLET_ID) } returns flow {
            emit(
                TangemPayCustomerState.Accounts(
                    paymentAccount = PaymentAccountActivationState.NotStarted,
                    moneyAccountUsd = MoneyAccountActivationState.Completed,
                    moneyAccountEur = null,
                ),
            )
        }
        val useCase = createUseCase()

        // Act
        useCase(USER_WALLET_ID, MoneyAccountCurrency.USD)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { analytics.send(any()) }
    }

    private fun TestScope.createUseCase() = IssueMoneyAccountUseCase(
        activateMoneyAccountUseCase = activateMoneyAccountUseCase,
        orderRepository = orderRepository,
        pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
        onboardingRepository = onboardingRepository,
        analytics = analytics,
        appCoroutineScope = TestAppCoroutineScope(this),
        timeSource = testScheduler.timeSource,
    )

    private fun customerInfo(): CustomerInfo {
        val customerTariffPlan = mockk<TangemPayCustomerTariffPlan> { every { plan } returns PLAN }
        return mockk { every { tariffPlan } returns customerTariffPlan }
    }

    private fun eurAccount(state: MoneyAccountEurActivationState) = TangemPayCustomerState.Accounts(
        paymentAccount = PaymentAccountActivationState.NotStarted,
        moneyAccountUsd = MoneyAccountActivationState.NotStarted,
        moneyAccountEur = state,
    )

    private fun provideCurrencyModels() = listOf(
        CurrencyModel(
            currency = MoneyAccountCurrency.USD,
            expectedRequest = CustomerOrderRequest.AccountIssueBankingUsd(depositCredentials = CREDENTIALS),
        ),
        CurrencyModel(
            currency = MoneyAccountCurrency.EUR,
            expectedRequest = CustomerOrderRequest.AccountIssueBankingEur(depositCredentials = CREDENTIALS),
        ),
    )

    private fun provideTestModels() = listOf(
        ActivationErrorModel(MoneyAccountActivationError.UserCancelled, IssueMoneyAccountError.UserCancelled),
        ActivationErrorModel(MoneyAccountActivationError.PersistenceFailed, IssueMoneyAccountError.Failed),
        ActivationErrorModel(MoneyAccountActivationError.Unknown, IssueMoneyAccountError.Failed),
    )

    internal data class ActivationErrorModel(
        val activationError: MoneyAccountActivationError,
        val expected: IssueMoneyAccountError,
    )

    internal data class CurrencyModel(
        val currency: MoneyAccountCurrency,
        val expectedRequest: CustomerOrderRequest,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val CREDENTIALS = MoneyAccountDepositCredentials(address = "0xDEPOSIT", signature = "0xSIGNATURE")
        val PLAN = TangemPayTariffPlan(
            id = "plan-basic",
            tierId = "BASIC",
            isBasicTier = true,
            name = "Basic",
            programName = "program-basic",
            descriptionItems = emptyList(),
        )
        val EUR_ISSUING = MoneyAccountEurActivationState.Issuing(
            step = MoneyAccountEurActivationState.Issuing.Step.AWAITING_TERMS_ACCEPTANCE,
        )
    }
}