package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.AccountFee
import com.tangem.domain.tangempay.model.AccountFeeGroupType
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.BankDetails
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetOnrampFeesUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.tangempay.MockBankCredentials
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

internal class GetBankDetailsUseCaseTest {

    private val onboardingRepository: OnboardingRepository = mockk()
    private val getOnrampFeesUseCase: GetOnrampFeesUseCase = mockk()
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()

    private val useCase = GetBankDetailsUseCase(
        onboardingRepository = onboardingRepository,
        getOnrampFeesUseCase = getOnrampFeesUseCase,
        moneyAccountFeatureToggles = moneyAccountFeatureToggles,
    )

    private val userWalletId = UserWalletId("011")

    @BeforeEach
    fun resetMocks() {
        clearMocks(onboardingRepository, getOnrampFeesUseCase, moneyAccountFeatureToggles)
        every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns null
        every { moneyAccountFeatureToggles.isMxnEnabled } returns false
        coEvery { onboardingRepository.getBankCredentials(userWalletId, MONEY_INSTANCE_ID) } returns CREDENTIALS.right()
        coEvery { onboardingRepository.getAllBankCredentials(userWalletId, MONEY_INSTANCE_ID) } returns ROUTES.right()
        coEvery { onboardingRepository.getAllBankCredentials(userWalletId, EUR_INSTANCE_ID) } returns
            EUR_ROUTES.right()
        coEvery { onboardingRepository.getBankCredentials(userWalletId, PAYMENT_INSTANCE_ID) } returns
            CREDENTIALS.right()
        coEvery { getOnrampFeesUseCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT) } returns FEES.right()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class MoneyAccount {

        @ParameterizedTest
        @MethodSource("provideRailsModels")
        fun `GIVEN saved profile with active account WHEN invoke THEN routes of the enabled rails without fees`(
            model: RailsModel,
        ) = runTest {
            // Arrange
            every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
            every { moneyAccountFeatureToggles.isMxnEnabled } returns model.isMxnEnabled

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT)

            // Assert
            assertThat(actual).isEqualTo(BankDetails(credentials = model.expected, onrampFees = null).right())
            coVerify(exactly = model.singleRouteRequests) {
                onboardingRepository.getBankCredentials(userWalletId, MONEY_INSTANCE_ID)
            }
            coVerify(exactly = model.allRailsRequests) {
                onboardingRepository.getAllBankCredentials(userWalletId, MONEY_INSTANCE_ID)
            }
            coVerify(exactly = 0) { onboardingRepository.getCustomerInfo(any()) }
            coVerify(exactly = 0) { getOnrampFeesUseCase(any(), any()) }
        }

        @ParameterizedTest
        @ValueSource(booleans = [false, true])
        fun `GIVEN credentials request fails WHEN invoke THEN its error returned`(isMxnEnabled: Boolean) = runTest {
            // Arrange
            every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
            every { moneyAccountFeatureToggles.isMxnEnabled } returns isMxnEnabled
            coEvery { onboardingRepository.getBankCredentials(userWalletId, MONEY_INSTANCE_ID) } returns
                TangemPayApiError.ServerUnavailable.left()
            coEvery { onboardingRepository.getAllBankCredentials(userWalletId, MONEY_INSTANCE_ID) } returns
                TangemPayApiError.ServerUnavailable.left()

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.ServerUnavailable.left())
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no money account instance WHEN invoke THEN activation required error without credentials request`(
            info: CustomerInfo,
        ) = runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(userWalletId) } returns info.right()

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.ProductInstanceNotFoundActivationRequired.left())
            coVerify(exactly = 0) { onboardingRepository.getBankCredentials(any(), any()) }
            coVerify(exactly = 0) { onboardingRepository.getAllBankCredentials(any(), any()) }
        }

        @ParameterizedTest
        @MethodSource("provideProfilesWithInactiveAccount")
        fun `GIVEN money account instance in any status WHEN invoke THEN its credentials requested`(
            info: CustomerInfo,
        ) = runTest {
            // Arrange
            every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns info

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT)

            // Assert
            assertThat(actual).isEqualTo(BankDetails(credentials = listOf(CREDENTIALS), onrampFees = null).right())
        }

        private fun provideTestModels() = listOf(
            customerInfo(instances = emptyList()),
            customerInfo(instances = listOf(paymentAccountInstance())),
            customerInfo(
                instances = listOf(
                    moneyAccountInstance().copy(
                        paymentAccountType = CustomerInfo.ProductInstance.PaymentAccountType.COLLATERAL_CARD,
                    ),
                ),
            ),
            customerInfo(instances = listOf(eurAccountInstance(), paymentAccountInstance())),
            customerInfo(
                instances = listOf(
                    moneyAccountInstance(currency = CustomerInfo.ProductInstance.BankingAccountCurrency.UNKNOWN),
                ),
            ),
        )

        private fun provideRailsModels() = listOf(
            RailsModel(
                isMxnEnabled = false,
                expected = listOf(CREDENTIALS),
                singleRouteRequests = 1,
                allRailsRequests = 0,
            ),
            RailsModel(isMxnEnabled = true, expected = ROUTES, singleRouteRequests = 0, allRailsRequests = 1),
        )

        private fun provideProfilesWithInactiveAccount() = listOf(
            customerInfo(
                instances = listOf(moneyAccountInstance(status = CustomerInfo.ProductInstance.Status.DEACTIVATED)),
            ),
            customerInfo(instances = listOf(moneyAccountInstance(status = CustomerInfo.ProductInstance.Status.NEW))),
            customerInfo(state = CustomerInfo.State.FORMER),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PaymentAccount {

        @Test
        fun `GIVEN saved profile with virtual account WHEN invoke THEN its credentials with the onramp fees`() =
            runTest {
                // Arrange
                every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
                every { moneyAccountFeatureToggles.isMxnEnabled } returns true

                // Act
                val actual = useCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT)

                // Assert
                assertThat(actual).isEqualTo(BankDetails(credentials = listOf(CREDENTIALS), onrampFees = FEES).right())
                coVerify(exactly = 1) { onboardingRepository.getBankCredentials(userWalletId, PAYMENT_INSTANCE_ID) }
                coVerify(exactly = 1) { getOnrampFeesUseCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT) }
                coVerify(exactly = 0) { onboardingRepository.getAllBankCredentials(any(), any()) }
            }

        @ParameterizedTest
        @MethodSource("provideFailureModels")
        fun `GIVEN credentials or fees request fails WHEN invoke THEN that error returned`(model: FailureModel) =
            runTest {
                // Arrange
                every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
                coEvery { onboardingRepository.getBankCredentials(userWalletId, PAYMENT_INSTANCE_ID) } returns
                    model.credentials
                coEvery { getOnrampFeesUseCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT) } returns model.fees

                // Act
                val actual = useCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT)

                // Assert
                assertThat(actual).isEqualTo(model.expected.left())
            }

        @Test
        fun `GIVEN profile without virtual account WHEN invoke THEN activation required error without requests`() =
            runTest {
                // Arrange
                coEvery { onboardingRepository.getCustomerInfo(userWalletId) } returns
                    customerInfo(instances = listOf(moneyAccountInstance())).right()

                // Act
                val actual = useCase(userWalletId, TangemPayProduct.PAYMENT_ACCOUNT)

                // Assert
                assertThat(actual).isEqualTo(TangemPayApiError.ProductInstanceNotFoundActivationRequired.left())
                coVerify(exactly = 0) { onboardingRepository.getBankCredentials(any(), any()) }
                coVerify(exactly = 0) { getOnrampFeesUseCase(any(), any()) }
            }

        private fun provideFailureModels() = listOf(
            FailureModel(
                credentials = TangemPayApiError.ServerUnavailable.left(),
                fees = FEES.right(),
                expected = TangemPayApiError.ServerUnavailable,
            ),
            FailureModel(
                credentials = CREDENTIALS.right(),
                fees = TangemPayApiError.UnknownWithoutCode.left(),
                expected = TangemPayApiError.UnknownWithoutCode,
            ),
        )
    }

    @ParameterizedTest
    @EnumSource(TangemPayProduct::class, names = ["BANKING_ACCOUNT", "PAYMENT_ACCOUNT"])
    fun `GIVEN no saved profile WHEN invoke THEN the instance of the fetched profile used`(type: TangemPayProduct) =
        runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(userWalletId) } returns customerInfo().right()

            // Act
            val actual = useCase(userWalletId, type)

            // Assert
            assertThat(actual).isEqualTo(type.expectedDetails().right())
            coVerify(exactly = 1) { onboardingRepository.getBankCredentials(userWalletId, type.instanceId()) }
        }

    @ParameterizedTest
    @EnumSource(TangemPayProduct::class, names = ["BANKING_ACCOUNT", "PAYMENT_ACCOUNT"])
    fun `GIVEN saved profile without the instance WHEN invoke THEN the profile is fetched`(type: TangemPayProduct) =
        runTest {
            // Arrange
            every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns
                customerInfo(instances = emptyList())
            coEvery { onboardingRepository.getCustomerInfo(userWalletId) } returns customerInfo().right()

            // Act
            val actual = useCase(userWalletId, type)

            // Assert
            assertThat(actual).isEqualTo(type.expectedDetails().right())
            coVerify(exactly = 1) { onboardingRepository.getCustomerInfo(userWalletId) }
        }

    @ParameterizedTest
    @EnumSource(TangemPayProduct::class, names = ["BANKING_ACCOUNT", "PAYMENT_ACCOUNT"])
    fun `GIVEN customer info fails WHEN invoke THEN its error returned without credentials request`(
        type: TangemPayProduct,
    ) = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(userWalletId) } returns TangemPayApiError.ServerUnavailable.left()

        // Act
        val actual = useCase(userWalletId, type)

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.ServerUnavailable.left())
        coVerify(exactly = 0) { onboardingRepository.getBankCredentials(any(), any()) }
        coVerify(exactly = 0) { getOnrampFeesUseCase(any(), any()) }
    }

    @ParameterizedTest
    @EnumSource(TangemPayProduct::class, names = ["BANKING_ACCOUNT", "PAYMENT_ACCOUNT"])
    fun `GIVEN invoked twice WHEN invoke THEN credentials requested every time`(type: TangemPayProduct) = runTest {
        // Arrange
        every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()

        // Act
        useCase(userWalletId, type)
        useCase(userWalletId, type)

        // Assert
        coVerify(exactly = 2) { onboardingRepository.getBankCredentials(userWalletId, type.instanceId()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EurAccount {

        @ParameterizedTest
        @ValueSource(booleans = [false, true])
        fun `GIVEN saved profile with EUR account WHEN invoke THEN its routes of all rails without fees`(
            isMxnEnabled: Boolean,
        ) = runTest {
            // Arrange
            every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
            every { moneyAccountFeatureToggles.isMxnEnabled } returns isMxnEnabled

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT_EUR)

            // Assert
            assertThat(actual).isEqualTo(BankDetails(credentials = EUR_ROUTES, onrampFees = null).right())
            coVerify(exactly = 1) { onboardingRepository.getAllBankCredentials(userWalletId, EUR_INSTANCE_ID) }
            coVerify(exactly = 0) { onboardingRepository.getAllBankCredentials(userWalletId, MONEY_INSTANCE_ID) }
            coVerify(exactly = 0) { onboardingRepository.getBankCredentials(any(), any()) }
            coVerify(exactly = 0) { onboardingRepository.getCustomerInfo(any()) }
            coVerify(exactly = 0) { getOnrampFeesUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN no saved profile WHEN invoke THEN the EUR instance of the fetched profile used`() = runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(userWalletId) } returns customerInfo().right()

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT_EUR)

            // Assert
            assertThat(actual).isEqualTo(BankDetails(credentials = EUR_ROUTES, onrampFees = null).right())
            coVerify(exactly = 1) { onboardingRepository.getAllBankCredentials(userWalletId, EUR_INSTANCE_ID) }
        }

        @Test
        fun `GIVEN routes of other rails next to the sepa one WHEN invoke THEN only the sepa route returned`() =
            runTest {
                // Arrange
                every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
                coEvery { onboardingRepository.getAllBankCredentials(userWalletId, EUR_INSTANCE_ID) } returns
                    (ROUTES + EUR_ROUTES).right()

                // Act
                val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT_EUR)

                // Assert
                assertThat(actual).isEqualTo(BankDetails(credentials = EUR_ROUTES, onrampFees = null).right())
            }

        @Test
        fun `GIVEN only routes of other rails WHEN invoke THEN the load error returned`() = runTest {
            // Arrange
            every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
            coEvery { onboardingRepository.getAllBankCredentials(userWalletId, EUR_INSTANCE_ID) } returns
                ROUTES.right()

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT_EUR)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.UnknownWithoutCode.left())
        }

        @Test
        fun `GIVEN credentials request fails WHEN invoke THEN its error returned`() = runTest {
            // Arrange
            every { onboardingRepository.getSavedCustomerInfo(userWalletId) } returns customerInfo()
            coEvery { onboardingRepository.getAllBankCredentials(userWalletId, EUR_INSTANCE_ID) } returns
                TangemPayApiError.ServerUnavailable.left()

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT_EUR)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.ServerUnavailable.left())
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no EUR account instance WHEN invoke THEN activation required error without credentials request`(
            info: CustomerInfo,
        ) = runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(userWalletId) } returns info.right()

            // Act
            val actual = useCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT_EUR)

            // Assert
            assertThat(actual).isEqualTo(TangemPayApiError.ProductInstanceNotFoundActivationRequired.left())
            coVerify(exactly = 0) { onboardingRepository.getBankCredentials(any(), any()) }
            coVerify(exactly = 0) { onboardingRepository.getAllBankCredentials(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            customerInfo(instances = emptyList()),
            customerInfo(instances = listOf(moneyAccountInstance(), paymentAccountInstance())),
            customerInfo(
                instances = listOf(
                    moneyAccountInstance(currency = CustomerInfo.ProductInstance.BankingAccountCurrency.USD),
                    moneyAccountInstance(currency = CustomerInfo.ProductInstance.BankingAccountCurrency.UNKNOWN),
                ),
            ),
        )
    }

    data class RailsModel(
        val isMxnEnabled: Boolean,
        val expected: List<BankCredentials>,
        val singleRouteRequests: Int,
        val allRailsRequests: Int,
    )

    data class FailureModel(
        val credentials: Either<TangemPayApiError, BankCredentials>,
        val fees: Either<TangemPayApiError, List<AccountFee>>,
        val expected: TangemPayApiError,
    )

    private fun TangemPayProduct.instanceId() = when (this) {
        TangemPayProduct.BANKING_ACCOUNT -> MONEY_INSTANCE_ID
        TangemPayProduct.PAYMENT_ACCOUNT -> PAYMENT_INSTANCE_ID
        TangemPayProduct.BANKING_ACCOUNT_EUR -> EUR_INSTANCE_ID
    }

    private fun TangemPayProduct.expectedDetails() = when (this) {
        TangemPayProduct.BANKING_ACCOUNT -> BankDetails(credentials = listOf(CREDENTIALS), onrampFees = null)
        TangemPayProduct.PAYMENT_ACCOUNT -> BankDetails(credentials = listOf(CREDENTIALS), onrampFees = FEES)
        TangemPayProduct.BANKING_ACCOUNT_EUR -> BankDetails(credentials = EUR_ROUTES, onrampFees = null)
    }

    private fun customerInfo(
        instances: List<CustomerInfo.ProductInstance> = listOf(
            eurAccountInstance(),
            moneyAccountInstance(),
            paymentAccountInstance(),
        ),
        state: CustomerInfo.State = CustomerInfo.State.ACTIVE,
    ) = CustomerInfo(
        customerId = "customer",
        paymentAccount = null,
        productInstances = instances,
        cards = emptyList(),
        kycStatus = KycStatus.APPROVED,
        state = state,
        fiatBalance = null,
        tariffPlan = null,
    )

    private fun moneyAccountInstance(
        status: CustomerInfo.ProductInstance.Status = CustomerInfo.ProductInstance.Status.ACTIVE,
        currency: CustomerInfo.ProductInstance.BankingAccountCurrency? = null,
    ) = accountInstance(
        id = MONEY_INSTANCE_ID,
        status = status,
        paymentAccountType = CustomerInfo.ProductInstance.PaymentAccountType.COLLATERAL_BANKING_ACCOUNT,
    ).copy(bankingAccountCurrency = currency)

    private fun eurAccountInstance() = accountInstance(
        id = EUR_INSTANCE_ID,
        status = CustomerInfo.ProductInstance.Status.ACTIVE,
        paymentAccountType = CustomerInfo.ProductInstance.PaymentAccountType.COLLATERAL_BANKING_ACCOUNT,
    ).copy(bankingAccountCurrency = CustomerInfo.ProductInstance.BankingAccountCurrency.EUR)

    private fun paymentAccountInstance() = accountInstance(
        id = PAYMENT_INSTANCE_ID,
        status = CustomerInfo.ProductInstance.Status.ACTIVE,
        paymentAccountType = CustomerInfo.ProductInstance.PaymentAccountType.COLLATERAL_VIRTUAL_ACCOUNT,
    )

    private fun accountInstance(
        id: String,
        status: CustomerInfo.ProductInstance.Status,
        paymentAccountType: CustomerInfo.ProductInstance.PaymentAccountType,
    ) = CustomerInfo.ProductInstance(
        id = id,
        cardId = "",
        frozenState = TangemPayCardFrozenState.Unfrozen,
        displayName = null,
        actualCardLimit = null,
        adminCardLimit = null,
        status = status,
        specificationDataType = CustomerInfo.ProductInstance.SpecificationDataType.ACCOUNT,
        paymentAccountType = paymentAccountType,
        bankingAccountCurrency = null,
    )

    private companion object {
        const val MONEY_INSTANCE_ID = "pi_money_account"
        const val PAYMENT_INSTANCE_ID = "pi_virtual_account"
        const val EUR_INSTANCE_ID = "pi_eur_account"

        val CREDENTIALS = MockBankCredentials.bankCredentials()
        val ROUTES = listOf(CREDENTIALS, MockBankCredentials.speiBankCredentials())
        val EUR_ROUTES = listOf(MockBankCredentials.sepaBankCredentials())
        val FEES = listOf(
            AccountFee(
                type = "ACH_ONRAMP",
                name = "ACH",
                paymentMethodId = "ACH",
                group = AccountFeeGroupType.ONRAMP,
                calculationType = FeeCalculationType.FIXED,
                amount = BigDecimal.ONE,
                currency = "USD",
            ),
        )
    }
}