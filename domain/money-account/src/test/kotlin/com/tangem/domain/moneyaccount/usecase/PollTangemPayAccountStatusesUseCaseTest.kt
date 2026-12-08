package com.tangem.domain.moneyaccount.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.model.CachePolicy
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.CustomerStatus
import com.tangem.domain.tangempay.model.CustomerSummary.KycStatus
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountEur.Activation.Status as EurStatus
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd.Activation.Status as MoneyStatus
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount.Activation.Status as PaymentStatus
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase
import com.tangem.domain.tangempay.utils.TangemPayCustomerStateConverter
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PollTangemPayAccountStatusesUseCaseTest {

    private val getCustomerSummaryUseCase: GetCustomerSummaryUseCase = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher = mockk()

    private val TestScope.useCase: PollTangemPayAccountStatusesUseCase
        get() = PollTangemPayAccountStatusesUseCase(
            getCustomerSummaryUseCase = getCustomerSummaryUseCase,
            fetchTangemPayAccountStatusesUseCase = FetchTangemPayAccountStatusesUseCase(
                paymentAccountStatusFetcher = paymentAccountStatusFetcher,
                moneyAccountStatusFetcher = moneyAccountStatusFetcher,
            ),
            timeSource = testTimeSource,
        )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            getCustomerSummaryUseCase,
            paymentAccountStatusFetcher,
            moneyAccountStatusFetcher,
        )
        coEvery { paymentAccountStatusFetcher.invoke(PaymentAccountStatusFetcher.Params(USER_WALLET_ID)) } returns
            Unit.right()
        coEvery { moneyAccountStatusFetcher.invoke(USER_WALLET_ID) } returns Unit.right()
    }

    @Test
    fun `GIVEN terminal summary WHEN invoke THEN statuses fetched once and polling stops`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returns terminalSummary().right()

        // Act
        useCase(USER_WALLET_ID).collect()

        // Assert
        assertThat(currentTime).isEqualTo(0)
        verifyFetched(times = 1)
    }

    @Test
    fun `GIVEN summary becomes terminal WHEN collected THEN every observed state emitted until terminal`() =
        runTest {
            // Arrange
            coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returnsMany listOf(
                inProgressSummary().right(),
                TangemPayApiError.Unspecified.left(),
                terminalSummary().right(),
            )

            // Act
            val actual = useCase(USER_WALLET_ID).toList()

            // Assert
            assertThat(actual).containsExactly(
                TangemPayCustomerStateConverter.convert(inProgressSummary()),
                TangemPayCustomerStateConverter.convert(terminalSummary()),
            ).inOrder()
        }

    @Test
    fun `GIVEN summary always in progress WHEN invoke THEN polling stops after 15 minutes`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returns
            inProgressSummary().right()

        // Act
        useCase(USER_WALLET_ID).collect()

        // Assert
        assertThat(currentTime).isEqualTo(15.minutes.inWholeMilliseconds)
        verifyFetched(times = 25)
    }

    @Test
    fun `GIVEN summary in progress WHEN first 2 minutes pass THEN statuses fetched every 10 seconds`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returns
            inProgressSummary().right()
        val job = launch { useCase(USER_WALLET_ID).collect() }

        // Act
        advanceTimeBy(2.minutes)
        runCurrent()

        // Assert
        verifyFetched(times = 13)
        job.cancel()
    }

    @Test
    fun `GIVEN 2 minutes of polling passed WHEN next minute passes THEN statuses fetched once`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returns
            inProgressSummary().right()
        val job = launch { useCase(USER_WALLET_ID).collect() }
        advanceTimeBy(2.minutes)
        runCurrent()

        // Act
        advanceTimeBy(1.minutes)
        runCurrent()

        // Assert
        verifyFetched(times = 14)
        job.cancel()
    }

    @Test
    fun `GIVEN in progress summary WHEN it becomes terminal THEN polling stops after next interval`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returnsMany listOf(
            inProgressSummary().right(),
            terminalSummary().right(),
        )

        // Act
        useCase(USER_WALLET_ID).collect()

        // Assert
        assertThat(currentTime).isEqualTo(10.seconds.inWholeMilliseconds)
        verifyFetched(times = 2)
    }

    @Test
    fun `GIVEN summary request fails WHEN invoke THEN polling continues until summary is terminal`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returnsMany listOf(
            TangemPayApiError.Unspecified.left(),
            terminalSummary().right(),
        )

        // Act
        useCase(USER_WALLET_ID).collect()

        // Assert
        verifyFetched(times = 2)
    }

    @Test
    fun `GIVEN summary always in progress WHEN caller cancels THEN polling stops`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returns
            inProgressSummary().right()
        val job = launch { useCase(USER_WALLET_ID).collect() }
        advanceTimeBy(1.minutes)
        runCurrent()

        // Act
        job.cancel()
        advanceTimeBy(5.minutes)

        // Assert
        verifyFetched(times = 7)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN summary state WHEN invoke THEN polling stops only on terminal state`(model: StateModel) =
        runTest {
            // Arrange
            coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.CACHE_FIRST) } returnsMany listOf(
                model.summary.right(),
                terminalSummary().right(),
            )

            // Act
            useCase(USER_WALLET_ID).collect()

            // Assert
            verifyFetched(times = if (model.isTerminal) 1 else 2)
        }

    data class StateModel(
        val name: String,
        val summary: CustomerSummary,
        val isTerminal: Boolean,
    ) {
        override fun toString(): String = name
    }

    private fun provideTestModels() = listOf(
        StateModel("blocked", summary(customerStatus = CustomerStatus.BLOCKED), isTerminal = true),
        StateModel(
            name = "former with issuing accounts",
            summary = summary(
                customerStatus = CustomerStatus.FORMER,
                kycStatus = KycStatus.APPROVED,
                paymentStatus = PaymentStatus.PROCESSING,
                moneyStatus = MoneyStatus.PROCESSING,
            ),
            isTerminal = true,
        ),
        StateModel("kyc required", summary(kycStatus = KycStatus.REQUIRED), isTerminal = true),
        StateModel("kyc in progress", summary(kycStatus = KycStatus.IN_PROGRESS), isTerminal = false),
        StateModel("kyc unknown", summary(kycStatus = KycStatus.UNKNOWN), isTerminal = false),
        StateModel("kyc declined", summary(kycStatus = KycStatus.DECLINED), isTerminal = true),
        StateModel("kyc approved", summary(kycStatus = KycStatus.APPROVED), isTerminal = true),
        StateModel(
            name = "payment account issuing",
            summary = summary(kycStatus = KycStatus.APPROVED, paymentStatus = PaymentStatus.PROCESSING),
            isTerminal = false,
        ),
        StateModel(
            name = "payment account awaiting deposit",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                paymentStatus = PaymentStatus.PROCESSING,
                paymentStep = PaymentAccount.Activation.Step.AWAITING_DEPOSIT,
            ),
            isTerminal = false,
        ),
        StateModel(
            name = "payment account awaiting deposit with money account not started",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                paymentStatus = PaymentStatus.PROCESSING,
                paymentStep = PaymentAccount.Activation.Step.AWAITING_DEPOSIT,
                moneyStatus = MoneyStatus.NOT_STARTED,
            ),
            isTerminal = false,
        ),
        StateModel(
            name = "money account awaiting kyc review",
            summary = summary(kycStatus = KycStatus.IN_PROGRESS, paymentStatus = PaymentStatus.COMPLETED),
            isTerminal = false,
        ),
        StateModel(
            name = "money account awaiting declined kyc",
            summary = summary(kycStatus = KycStatus.DECLINED, paymentStatus = PaymentStatus.COMPLETED),
            isTerminal = true,
        ),
        StateModel(
            name = "money account issuing",
            summary = summary(kycStatus = KycStatus.APPROVED, moneyStatus = MoneyStatus.PROCESSING),
            isTerminal = false,
        ),
        StateModel(
            name = "payment account failed",
            summary = summary(kycStatus = KycStatus.APPROVED, paymentStatus = PaymentStatus.FAILED),
            isTerminal = true,
        ),
        StateModel(
            name = "money account deactivated",
            summary = summary(kycStatus = KycStatus.APPROVED, moneyStatus = MoneyStatus.DEACTIVATED),
            isTerminal = true,
        ),
        StateModel(
            name = "both accounts completed",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                paymentStatus = PaymentStatus.COMPLETED,
                moneyStatus = MoneyStatus.COMPLETED,
            ),
            isTerminal = true,
        ),
        StateModel(
            name = "cdd customer with money account completed and payment account not started",
            summary = cddSummaryWithMoneyAccountCompleted(),
            isTerminal = true,
        ),
        StateModel(
            name = "eur account absent with payment completed",
            summary = summary(kycStatus = KycStatus.APPROVED, paymentStatus = PaymentStatus.COMPLETED, eurStatus = null),
            isTerminal = true,
        ),
        StateModel(
            name = "eur account issuing",
            summary = summary(kycStatus = KycStatus.APPROVED, eurStatus = EurStatus.PROCESSING),
            isTerminal = false,
        ),
        StateModel(
            name = "eur account awaiting kyc step",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                eurStatus = EurStatus.PROCESSING,
                eurStep = MoneyAccountEur.Activation.Step.AWAITING_KYC,
            ),
            isTerminal = false,
        ),
        StateModel(
            name = "eur account awaiting wallet signature with other accounts completed",
            summary = summary(
                kycStatus = KycStatus.APPROVED,
                paymentStatus = PaymentStatus.COMPLETED,
                moneyStatus = MoneyStatus.COMPLETED,
                eurStatus = EurStatus.PROCESSING,
                eurStep = MoneyAccountEur.Activation.Step.AWAITING_WALLET_SIGNATURE,
            ),
            isTerminal = false,
        ),
        StateModel(
            name = "eur account awaiting required kyc",
            summary = summary(
                customerStatus = CustomerStatus.ACTIVE,
                kycStatus = KycStatus.REQUIRED,
                paymentStatus = PaymentStatus.COMPLETED,
                moneyStatus = MoneyStatus.COMPLETED,
                eurStatus = EurStatus.PROCESSING,
            ),
            isTerminal = true,
        ),
        StateModel(
            name = "eur account failed",
            summary = summary(kycStatus = KycStatus.APPROVED, eurStatus = EurStatus.FAILED),
            isTerminal = true,
        ),
        StateModel(
            name = "eur account completed",
            summary = summary(kycStatus = KycStatus.APPROVED, eurStatus = EurStatus.COMPLETED),
            isTerminal = true,
        ),
    )

    private fun cddSummaryWithMoneyAccountCompleted() = summary(
        customerStatus = CustomerStatus.ACTIVE,
        kycStatus = KycStatus.IN_PROGRESS,
        paymentStatus = PaymentStatus.NOT_STARTED,
        moneyStatus = MoneyStatus.COMPLETED,
    )

    private fun verifyFetched(times: Int) {
        coVerify(exactly = times) {
            paymentAccountStatusFetcher.invoke(PaymentAccountStatusFetcher.Params(USER_WALLET_ID))
        }
        coVerify(exactly = times) { moneyAccountStatusFetcher.invoke(USER_WALLET_ID) }
    }

    private fun inProgressSummary() = summary(kycStatus = KycStatus.IN_PROGRESS)

    private fun terminalSummary() = summary(kycStatus = KycStatus.DECLINED)

    private fun summary(
        customerStatus: CustomerStatus = CustomerStatus.NEW,
        kycStatus: KycStatus = KycStatus.REQUIRED,
        paymentStatus: PaymentStatus = PaymentStatus.NOT_STARTED,
        paymentStep: PaymentAccount.Activation.Step? = null,
        moneyStatus: MoneyStatus = MoneyStatus.NOT_STARTED,
        eurStatus: EurStatus? = EurStatus.NOT_STARTED,
        eurStep: MoneyAccountEur.Activation.Step? = null,
    ) = CustomerSummary(
        customerId = "customer",
        customerStatus = customerStatus,
        isHidden = false,
        kycStatus = kycStatus,
        paymentAccount = PaymentAccount(
            id = null,
            activation = PaymentAccount.Activation(status = paymentStatus, step = paymentStep, failureReason = null),
            cards = CustomerSummary.Cards(active = 0, frozen = 0, pending = 0),
        ),
        moneyAccountUsd = MoneyAccountUsd(
            id = null,
            activation = MoneyAccountUsd.Activation(status = moneyStatus, step = null, failureReason = null),
        ),
        moneyAccountEur = eurStatus?.let { status ->
            MoneyAccountEur(
                id = null,
                orderId = null,
                activation = MoneyAccountEur.Activation(status = status, step = eurStep, failureReason = null),
            )
        },
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}