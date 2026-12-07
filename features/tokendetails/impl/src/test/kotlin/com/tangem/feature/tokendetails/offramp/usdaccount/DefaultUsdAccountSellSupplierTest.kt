package com.tangem.feature.tokendetails.offramp.usdaccount

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.tangempay.TangemPayEligibility
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.settings.usercountry.models.UserCountry
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusCache
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.CheckTangemPayEligibilityUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultUsdAccountSellSupplierTest {
    private val featureToggles: UsdAccountSellFeatureToggles = mockk()
    private val walletEligibility: TangemPayEligibilityManager = mockk()
    private val experiments: ABTestsManager = mockk()
    private val repository: OnboardingRepository = mockk()
    private val eligibility: CheckTangemPayEligibilityUseCase = mockk()
    private val getUserCountry: GetUserCountryUseCase = mockk()
    private val moneyFetcher: MoneyAccountStatusFetcher = mockk()
    private val paymentFetcher: PaymentAccountStatusFetcher = mockk()
    private val moneySupplier: MoneyAccountStatusSupplier = mockk()
    private val paymentCache: PaymentAccountStatusCache = mockk()
    private val paymentSupplier: PaymentAccountStatusSupplier = mockk()
    private val walletId = UserWalletId("0011")
    private val supplier = DefaultUsdAccountSellSupplier(
        featureToggles = featureToggles,
        abTestsManager = experiments,
        onboardingRepository = repository,
        eligibility = UsdAccountSellEligibility(
            walletEligibility = walletEligibility,
            getUserCountry = getUserCountry,
            fetchUserCountry = mockk(),
            checkEligibility = eligibility,
        ),
        statusSource = UsdAccountSellStatusSource(
            moneyStatusFetcher = moneyFetcher,
            moneyStatusSupplier = moneySupplier,
            paymentStatusFetcher = paymentFetcher,
            paymentStatusCache = paymentCache,
            paymentStatusSupplier = paymentSupplier,
        ),
    )

    @BeforeEach
    fun setup() {
        every { experiments.hasFetchedVariants(any()) } returns true
        coEvery {
            walletEligibility.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
        } returns listOf(walletId)
        every { featureToggles.isUsdAccountSellEnabled } returns true
        every { getUserCountry.invokeSync() } returns UserCountry.from("US").right()
    }

    @Test
    fun `GIVEN release toggle is disabled WHEN sell THEN does not read the experiment or call Pay`() = runTest {
        // Arrange
        every { featureToggles.isUsdAccountSellEnabled } returns false
        every { experiments.peekValue("twi_1979_offramp_usd_account") } returns "treatment"

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isNull()
        verify(exactly = 0) { experiments.peekValue(any()) }
        verify(exactly = 0) { experiments.getCachedValue(any()) }
        verify(exactly = 0) { getUserCountry.invokeSync() }
        coVerify(exactly = 0) { eligibility(any(), any(), any()) }
    }

    @Test
    fun `GIVEN release toggle is disabled WHEN refreshing account THEN status is not fetched`() = runTest {
        // Arrange
        every { featureToggles.isUsdAccountSellEnabled } returns false

        // Act
        val status = supplier.refreshActiveAccount(walletId)

        // Assert
        assertThat(status).isNull()
        coVerify(exactly = 0) { moneyFetcher(walletId) }
    }

    @Test
    fun `GIVEN unsupported country WHEN sell THEN routes to Moonpay without exposure`() = runTest {
        // Arrange
        every { experiments.peekValue("twi_1979_offramp_usd_account") } returns "treatment"
        coEvery { eligibility(TangemPayProduct.BANKING_ACCOUNT, "US", null) } returns
            TangemPayEligibility(false, "US", null).right()

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isNull()
        verify(exactly = 0) { experiments.getCachedValue(any()) }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = ["off", "unknown"])
    fun `GIVEN experiment is disabled or unavailable WHEN sell THEN skips Pay lookups`(variant: String?) = runTest {
        // Arrange
        every { experiments.peekValue("twi_1979_offramp_usd_account") } returns variant

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isNull()
        verify(exactly = 0) { experiments.getCachedValue(any()) }
        verify(exactly = 0) { getUserCountry.invokeSync() }
        coVerify(exactly = 0) { eligibility(any(), any(), any()) }
        coVerify(exactly = 0) { moneyFetcher(any<UserWalletId>()) }
    }

    @Test
    fun `GIVEN eligible control user WHEN sell THEN uses Moonpay and records exposure`() = runTest {
        // Arrange
        givenEligible("control")

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isNull()
        verify(exactly = 1) { experiments.getCachedValue("twi_1979_offramp_usd_account") }
        coVerify(exactly = 0) { moneyFetcher(walletId) }
    }

    @Test
    fun `GIVEN treatment without a Pay customer WHEN sell THEN shows choice with no account`() = runTest {
        // Arrange
        givenEligible("treatment")
        coEvery { repository.hasTangemPayInWallet(walletId) } returns false.right()

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isEqualTo(UsdAccountSellStatus.None)
        verify(exactly = 1) { experiments.getCachedValue("twi_1979_offramp_usd_account") }
        coVerify(exactly = 0) { moneyFetcher(walletId) }
    }

    @Test
    fun `GIVEN eligible treatment WHEN Pay is unavailable THEN records exposure before fallback to Moonpay`() = runTest {
        // Arrange
        givenEligible("treatment")
        coEvery { repository.hasTangemPayInWallet(walletId) } returns TangemPayApiError.ServerUnavailable.left()

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isNull()
        verify(exactly = 1) { experiments.getCachedValue("twi_1979_offramp_usd_account") }
        coVerifyOrder {
            experiments.getCachedValue("twi_1979_offramp_usd_account")
            repository.hasTangemPayInWallet(walletId)
        }
    }

    @Test
    fun `GIVEN treatment and rejected KYC WHEN sell THEN shows choice with rejected account`() = runTest {
        // Arrange
        givenEligible("treatment")
        coEvery { repository.hasTangemPayInWallet(walletId) } returns true.right()
        givenMoneyRefresh(MoneyAccountStatusValue.Empty)
        givenPaymentRefresh(PaymentAccountStatusValue.UnderReview(StatusSource.ACTUAL, KycStatus.REJECTED, "id"))

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isEqualTo(UsdAccountSellStatus.Rejected("id"))
        verify(exactly = 1) { experiments.getCachedValue("twi_1979_offramp_usd_account") }
    }

    @Test
    fun `GIVEN Pay status snapshots WHEN resolved THEN distinguishes pending none and unavailable`() {
        // Arrange
        val pending = PaymentAccountStatusValue.UnderReview(StatusSource.ACTUAL, KycStatus.PENDING, "id")
        val verified = PaymentAccountStatusValue.Verified(StatusSource.ACTUAL)

        // Act
        val statuses = listOf(pending, verified, PaymentAccountStatusValue.Loading, PaymentAccountStatusValue.Empty)
            .map { resolveUsdAccountSellStatus(MoneyAccountStatusValue.Empty, it) }

        // Assert
        assertThat(statuses).containsExactly(
            UsdAccountSellStatus.VerificationInProgress,
            UsdAccountSellStatus.None,
            null,
            null,
        ).inOrder()
    }

    @Test
    fun `GIVEN treatment and active account WHEN sell THEN routes using the freshly fetched state`() = runTest {
        // Arrange
        val active = MoneyAccountStatusValue.Account.Active(
            source = StatusSource.ACTUAL,
            cryptoCurrency = mockk(),
            balance = mockk(),
            customerId = "customer",
            productInstanceId = "product",
            error = null,
            isKycAdditionalInfoRequired = false,
            isBankOfframpAvailable = true,
        )
        givenEligible("treatment")
        coEvery { repository.hasTangemPayInWallet(walletId) } returns true.right()
        givenMoneyRefresh(active)

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isEqualTo(UsdAccountSellStatus.Active(active))
        coVerify(exactly = 0) { paymentFetcher(walletId) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["fresh", "cached", "blank"])
    fun `GIVEN refreshed account WHEN resolving transfer THEN only actual address is returned`(
        scenario: String,
    ) = runTest {
        // Arrange
        val address = if (scenario == "blank") "" else "fresh-deposit-address"
        val isActual = scenario != "cached"
        val account = MoneyAccountStatusValue.Account.Active(
            source = if (isActual) StatusSource.ACTUAL else StatusSource.ONLY_CACHE,
            cryptoCurrency = mockk(),
            balance = mockk { every { depositAddress } returns address },
            customerId = "customer",
            productInstanceId = "product",
            error = null,
            isKycAdditionalInfoRequired = false,
            isBankOfframpAvailable = true,
        )
        givenMoneyRefresh(account)

        // Act
        val status = supplier.refreshActiveAccount(walletId)

        // Assert
        assertThat(status?.account?.balance?.depositAddress).isEqualTo(address.takeIf { scenario == "fresh" })
        if (scenario != "fresh") assertThat(status).isNull()
    }

    @Test
    fun `GIVEN USD refresh fails WHEN resolving transfer THEN no account is returned`() = runTest {
        // Arrange
        coEvery { moneyFetcher(walletId) } returns IllegalStateException().left()

        // Act
        val status = supplier.refreshActiveAccount(walletId)

        // Assert
        assertThat(status).isNull()
    }

    @ParameterizedTest
    @ValueSource(strings = ["control", "treatment"])
    fun `GIVEN incompatible wallet WHEN selling THEN exposure is not recorded`(variant: String) = runTest {
        // Arrange
        givenEligible(variant)
        coEvery {
            walletEligibility.getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
        } returns emptyList()

        // Act
        val status = supplier.resolve(walletId)

        // Assert
        assertThat(status).isNull()
        verify(exactly = 0) { experiments.getCachedValue(any()) }
    }

    @Test
    fun `GIVEN USD refresh unavailable and verified Payment WHEN observing Sell THEN result is unconfirmed`() =
        runTest {
            // Arrange
            every { moneySupplier(walletId) } returns flowOf(
                AccountStatus.Money(
                    account = Account.Money(userWalletId = walletId, currency = MoneyAccountCurrency.USD),
                    value = MoneyAccountStatusValue.Error.Unavailable,
                ),
            )
            every { paymentSupplier(walletId) } returns
                flowOf(AccountStatus.Payment(Account.Payment(userWalletId = walletId), PaymentAccountStatusValue.Verified(StatusSource.ACTUAL)))

            // Act
            val update = supplier(walletId).first()

            // Assert
            assertThat(update).isEqualTo(UsdAccountSellStatusUpdate.Unconfirmed)
        }

    private fun givenMoneyRefresh(status: MoneyAccountStatusValue) {
        coEvery { moneyFetcher(walletId) } returns Unit.right()
        coEvery { moneySupplier.getSyncOrNull(walletId) } returns AccountStatus.Money(
            account = Account.Money(userWalletId = walletId, currency = MoneyAccountCurrency.USD),
            value = status,
        )
    }

    private fun givenPaymentRefresh(value: PaymentAccountStatusValue) {
        coEvery { paymentFetcher(walletId) } returns Unit.right()
        coEvery { paymentCache.getSyncOrNull(walletId) } returns AccountStatus.Payment(Account.Payment(userWalletId = walletId), value)
    }

    private fun givenEligible(variant: String) {
        every { experiments.peekValue("twi_1979_offramp_usd_account") } returns variant
        coEvery { eligibility(TangemPayProduct.BANKING_ACCOUNT, "US", null) } returns
            TangemPayEligibility(true, "US", null).right()
        every { experiments.getCachedValue("twi_1979_offramp_usd_account") } returns variant
    }
}