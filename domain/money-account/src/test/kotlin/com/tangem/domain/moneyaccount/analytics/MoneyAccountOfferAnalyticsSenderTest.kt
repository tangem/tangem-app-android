package com.tangem.domain.moneyaccount.analytics

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.TangemPayCustomerTariffPlan
import com.tangem.domain.models.account.TangemPayTariffPlan
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.ProductSet
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.model.CustomerSummary.MoneyAccountUsd
import com.tangem.domain.tangempay.model.CustomerSummary.PaymentAccount
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountOfferAnalyticsSenderTest {

    private val getCustomerSummaryUseCase: GetCustomerSummaryUseCase = mockk()
    private val onboardingRepository: OnboardingRepository = mockk()
    private val analytics: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    private val sender = MoneyAccountOfferAnalyticsSender(
        getCustomerSummaryUseCase = getCustomerSummaryUseCase,
        onboardingRepository = onboardingRepository,
        analytics = analytics,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(getCustomerSummaryUseCase, onboardingRepository, analytics)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN customer products and plan WHEN eur offer opened THEN open account screen event sent`(
        model: OfferModel,
    ) = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, any()) } returns model.summary
        every { onboardingRepository.getSavedCustomerInfo(USER_WALLET_ID) } returns model.plan?.let(::customerInfo)

        // Act
        sender.onOfferOpened(userWalletId = USER_WALLET_ID, currency = MoneyAccountCurrency.EUR)

        // Assert
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.OpenAccountScreenOpened(
                    currency = MoneyAccountCurrency.EUR,
                    plan = model.plan,
                    products = model.expectedProducts,
                ),
            )
        }
    }

    private fun provideTestModels() = listOf(
        OfferModel(
            summary = summary(
                paymentStatus = PaymentAccount.Activation.Status.COMPLETED,
                usdStatus = MoneyAccountUsd.Activation.Status.COMPLETED,
            ).right(),
            plan = PLUS_PLAN,
            expectedProducts = ProductSet.CARD_AND_ACCOUNT,
        ),
        OfferModel(
            summary = summary(
                paymentStatus = PaymentAccount.Activation.Status.COMPLETED,
                usdStatus = MoneyAccountUsd.Activation.Status.NOT_STARTED,
            ).right(),
            plan = BASIC_PLAN,
            expectedProducts = ProductSet.CARD,
        ),
        OfferModel(
            summary = summary(
                paymentStatus = PaymentAccount.Activation.Status.PROCESSING,
                usdStatus = MoneyAccountUsd.Activation.Status.COMPLETED,
            ).right(),
            plan = BASIC_PLAN,
            expectedProducts = ProductSet.ACCOUNT,
        ),
        OfferModel(
            summary = summary(
                paymentStatus = PaymentAccount.Activation.Status.PROCESSING,
                usdStatus = MoneyAccountUsd.Activation.Status.FAILED,
            ).right(),
            plan = null,
            expectedProducts = null,
        ),
        OfferModel(
            summary = TangemPayApiError.Unspecified.left(),
            plan = PLUS_PLAN,
            expectedProducts = null,
        ),
    )

    data class OfferModel(
        val summary: Either<TangemPayApiError, CustomerSummary>,
        val plan: TangemPayTariffPlan?,
        val expectedProducts: ProductSet?,
    )

    private fun customerInfo(plan: TangemPayTariffPlan): CustomerInfo {
        val customerTariffPlan = mockk<TangemPayCustomerTariffPlan> { every { this@mockk.plan } returns plan }
        return mockk { every { tariffPlan } returns customerTariffPlan }
    }

    private fun summary(
        paymentStatus: PaymentAccount.Activation.Status,
        usdStatus: MoneyAccountUsd.Activation.Status,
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
            activation = MoneyAccountUsd.Activation(status = usdStatus, step = null, failureReason = null),
        ),
        moneyAccountEur = null,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")

        val BASIC_PLAN = TangemPayTariffPlan(
            id = "plan-basic",
            tierId = "BASIC",
            isBasicTier = true,
            name = "Basic",
            programName = "program-basic",
            descriptionItems = emptyList(),
        )
        val PLUS_PLAN = BASIC_PLAN.copy(id = "plan-plus", tierId = "PLUS", isBasicTier = false, name = "Plus")
    }
}