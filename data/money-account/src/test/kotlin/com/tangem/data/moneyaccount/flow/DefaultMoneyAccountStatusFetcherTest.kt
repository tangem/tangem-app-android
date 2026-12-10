package com.tangem.data.moneyaccount.flow

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.google.common.truth.Truth.assertThat
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.data.moneyaccount.contribution.MoneyAccountContributionsFetcher
import com.tangem.data.moneyaccount.store.MoneyAccountStatusesStore
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayEligibilityType
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.currency.MoneyAccountCurrencyFactory
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.moneyaccount.usecase.GetMoneyAccountBalanceUseCase
import com.tangem.domain.tangempay.model.CachePolicy
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.model.CustomerSummary
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.usecase.GetCustomerSummaryUseCase
import com.tangem.domain.tangempay.usecase.ResolveMoneyAccountStatusFromSummaryUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.wallets.derivations.DerivationsRepository
import com.tangem.security.DeviceSecurityInfoProvider
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultMoneyAccountStatusFetcherTest {

    private val moneyAccountStatusesStore: MoneyAccountStatusesStore = mockk(relaxed = true)
    private val onboardingRepository: OnboardingRepository = mockk()
    private val deviceSecurity: DeviceSecurityInfoProvider = mockk(relaxed = true)
    private val getMoneyAccountBalanceUseCase: GetMoneyAccountBalanceUseCase = mockk()
    private val moneyAccountCurrencyFactory: MoneyAccountCurrencyFactory = mockk()
    private val cryptoCurrency: CryptoCurrency.Token = mockk()
    private val eurCryptoCurrency: CryptoCurrency.Token = mockk()
    private val resolveMoneyAccountStatusFromSummaryUseCase: ResolveMoneyAccountStatusFromSummaryUseCase = mockk()
    private val getCustomerSummaryUseCase: GetCustomerSummaryUseCase = mockk()
    private val summary: CustomerSummary = mockk()
    private val networkConnectionManager: NetworkConnectionManager = mockk()
    private val contributionsFetcher: MoneyAccountContributionsFetcher = mockk()
    private val derivationsRepository: DerivationsRepository = mockk()

    private val fetcher = DefaultMoneyAccountStatusFetcher(
        moneyAccountStatusesStore = moneyAccountStatusesStore,
        onboardingRepository = onboardingRepository,
        dispatchers = TestingCoroutineDispatcherProvider(),
        getMoneyAccountBalanceUseCase = getMoneyAccountBalanceUseCase,
        deviceSecurity = deviceSecurity,
        moneyAccountCurrencyFactory = moneyAccountCurrencyFactory,
        resolveMoneyAccountStatusFromSummaryUseCase = resolveMoneyAccountStatusFromSummaryUseCase,
        getCustomerSummaryUseCase = getCustomerSummaryUseCase,
        networkConnectionManager = networkConnectionManager,
        contributionsFetcher = contributionsFetcher,
        derivationsRepository = derivationsRepository,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            moneyAccountStatusesStore,
            onboardingRepository,
            getMoneyAccountBalanceUseCase,
            moneyAccountCurrencyFactory,
            resolveMoneyAccountStatusFromSummaryUseCase,
            getCustomerSummaryUseCase,
            summary,
            networkConnectionManager,
            contributionsFetcher,
            derivationsRepository,
        )
        coEvery { derivationsRepository.findMissingDerivations(any(), any()) } returns emptyMap()
        every { networkConnectionManager.isOnlineSync } returns true
        every { summary.customerStatus } returns CustomerSummary.CustomerStatus.ACTIVE
        every { summary.kycStatus } returns CustomerSummary.KycStatus.APPROVED
        coEvery { contributionsFetcher.fetch(USER_WALLET_ID, cryptoCurrency) } returns Unit
        every { deviceSecurity.isRooted } returns false
        coEvery { moneyAccountStatusesStore.getSyncOrNull(USER_WALLET_ID, MoneyAccountCurrency.USD) } returns null
        coEvery { moneyAccountStatusesStore.getSyncOrNull(USER_WALLET_ID, MoneyAccountCurrency.EUR) } returns null
        every { moneyAccountCurrencyFactory.create(USER_WALLET_ID, any()) } returns cryptoCurrency
        coEvery {
            getMoneyAccountBalanceUseCase(USER_WALLET_ID, any(), cryptoCurrency)
        } returns IllegalStateException().left()
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.REFRESH) } returns summary.right()
        coEvery { resolveMoneyAccountStatusFromSummaryUseCase(USER_WALLET_ID, summary, MoneyAccountCurrency.USD) } returns null
        coEvery {
            resolveMoneyAccountStatusFromSummaryUseCase(USER_WALLET_ID, summary, MoneyAccountCurrency.EUR)
        } returns MoneyAccountStatusValue.Empty
        coEvery { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) } returns true.right()
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo().right()
        coEvery {
            onboardingRepository.fetchCustomerEligibility(USER_WALLET_ID)
        } returns TangemPayApiError.ServerUnavailable.left()
    }

    @Test
    fun `GIVEN summary resolves status WHEN invoke THEN it is stored without customer me`() = runTest {
        // Arrange
        val resolved = MoneyAccountStatusValue.Onboarding.Activating(
            source = StatusSource.ACTUAL,
            customerId = CUSTOMER_ID,
            step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
        )
        coEvery { resolveMoneyAccountStatusFromSummaryUseCase(USER_WALLET_ID, summary, MoneyAccountCurrency.USD) } returns resolved

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(resolved)
        coVerify(exactly = 0) { onboardingRepository.getCustomerInfo(any()) }
    }

    @Test
    fun `GIVEN summary resolves eur status WHEN invoke THEN it is stored for eur account`() = runTest {
        // Arrange
        val resolved = MoneyAccountStatusValue.Onboarding.ActionRequired(
            source = StatusSource.ACTUAL,
            customerId = CUSTOMER_ID,
            orderId = ORDER_ID,
            action = MoneyAccountStatusValue.Onboarding.ActionRequired.Action.AcceptTerms(termsDocuments = emptyList()),
        )
        coEvery { resolveMoneyAccountStatusFromSummaryUseCase(USER_WALLET_ID, summary, MoneyAccountCurrency.EUR) } returns resolved

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(usdValue = activating(), eurValue = resolved)
        coVerify(exactly = 1) { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) }
        coVerify(exactly = 1) { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.REFRESH) }
    }

    @ParameterizedTest
    @MethodSource("provideEurOpenedAccountModels")
    fun `GIVEN eur account opened WHEN invoke THEN status comes from the eur instance without eligibility`(
        model: EurOpenedAccountModel,
    ) = runTest {
        // Arrange
        coEvery { resolveMoneyAccountStatusFromSummaryUseCase(USER_WALLET_ID, summary, MoneyAccountCurrency.USD) } returns activating()
        stubEurOpened()
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            eurAccountStatus = model.eurAccountStatus,
            state = model.state,
        ).right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(usdValue = activating(), eurValue = model.expected)
        coVerify(exactly = 0) { onboardingRepository.fetchCustomerEligibility(any()) }
    }

    @Test
    fun `GIVEN usd and eur opened WHEN invoke THEN customer info fetched once and eligibility only for usd`() =
        runTest {
            // Arrange
            stubEurOpened()
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
                accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
                eurAccountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
            ).right()
            coEvery {
                onboardingRepository.fetchCustomerEligibility(USER_WALLET_ID)
            } returns listOf(TangemPayEligibilityType.BANK_OFFRAMP).right()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(usdValue = active().copy(isBankOfframpAvailable = true), eurValue = eurActive())
            coVerify(exactly = 1) { onboardingRepository.getCustomerInfo(USER_WALLET_ID) }
            coVerify(exactly = 1) { onboardingRepository.fetchCustomerEligibility(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN eur account active AND eur key not derived WHEN invoke THEN eur status is not synced`() = runTest {
        // Arrange
        coEvery { resolveMoneyAccountStatusFromSummaryUseCase(USER_WALLET_ID, summary, MoneyAccountCurrency.USD) } returns activating()
        stubEurOpened()
        coEvery {
            getMoneyAccountBalanceUseCase(USER_WALLET_ID, MoneyAccountCurrency.EUR, eurCryptoCurrency)
        } returns IllegalStateException().left()
        coEvery {
            derivationsRepository.findMissingDerivations(USER_WALLET_ID, listOf(eurCryptoCurrency))
        } returns mapOf(SEED_KEY to listOf(EUR_DERIVATION_PATH))
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            eurAccountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
        ).right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(
            usdValue = activating(),
            eurValue = eurActive().copy(balance = null, error = MoneyAccountStatusValue.Error.NotSynced),
        )
    }

    @Test
    fun `GIVEN cached eur onboarding AND summary request fails WHEN invoke THEN cached eur status is stored`() =
        runTest {
            // Arrange
            mockCachedAccount(value = activating(), currency = MoneyAccountCurrency.EUR)
            coEvery {
                getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.REFRESH)
            } returns TangemPayApiError.ServerUnavailable.left()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(
                usdValue = MoneyAccountStatusValue.Empty,
                eurValue = activating().copy(source = StatusSource.ONLY_CACHE),
            )
        }

    @Test
    fun `GIVEN cached eur onboarding AND wallet check fails WHEN invoke THEN cached eur status is stored`() =
        runTest {
            // Arrange
            mockCachedAccount(value = activating(), currency = MoneyAccountCurrency.EUR)
            coEvery {
                onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID)
            } returns TangemPayApiError.ServerUnavailable.left()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(
                usdValue = MoneyAccountStatusValue.Empty,
                eurValue = activating().copy(source = StatusSource.ONLY_CACHE),
            )
        }

    @Test
    fun `GIVEN summary request fails WHEN invoke THEN empty is stored without customer me`() = runTest {
        // Arrange
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.REFRESH) } returns TangemPayApiError.Unspecified.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Empty)
        coVerify(exactly = 0) { resolveMoneyAccountStatusFromSummaryUseCase(any(), any(), any()) }
        coVerify(exactly = 0) { onboardingRepository.getCustomerInfo(any()) }
    }

    @Test
    fun `GIVEN customer info is unavailable WHEN invoke THEN unavailable is stored`() = runTest {
        // Arrange
        coEvery {
            onboardingRepository.getCustomerInfo(USER_WALLET_ID)
        } returns TangemPayApiError.ServerUnavailable.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Error.Unavailable)
    }

    @Test
    fun `GIVEN wallet has no tangem pay WHEN invoke THEN empty is stored without summary request`() = runTest {
        // Arrange
        coEvery { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) } returns false.right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Empty)
        coVerify(exactly = 0) { getCustomerSummaryUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN cached account AND wallet check not found WHEN invoke THEN empty is stored`() = runTest {
        // Arrange
        mockCachedAccount(active())
        coEvery {
            onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID)
        } returns TangemPayApiError.NotFound.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Empty)
        coVerify(exactly = 0) { getCustomerSummaryUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN no cache AND wallet check fails WHEN invoke THEN empty is stored`() = runTest {
        // Arrange
        coEvery {
            onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID)
        } returns TangemPayApiError.ServerUnavailable.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Empty)
        coVerify(exactly = 0) { getCustomerSummaryUseCase(any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideCachedAccountErrorModels")
    fun `GIVEN cached account AND wallet check fails WHEN invoke THEN cached account with error is stored`(
        model: CachedAccountErrorModel,
    ) = runTest {
        // Arrange
        mockCachedAccount(model.cached)
        every { networkConnectionManager.isOnlineSync } returns model.isOnline
        coEvery { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) } returns model.error.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(model.expected)
        coVerify(exactly = 0) { getCustomerSummaryUseCase(any(), any()) }
    }

    @ParameterizedTest
    @MethodSource("provideCachedAccountErrorModels")
    fun `GIVEN cached account AND summary request fails WHEN invoke THEN cached account with error is stored`(
        model: CachedAccountErrorModel,
    ) = runTest {
        // Arrange
        mockCachedAccount(model.cached)
        every { networkConnectionManager.isOnlineSync } returns model.isOnline
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.REFRESH) } returns model.error.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(model.expected)
        coVerify(exactly = 0) { onboardingRepository.getCustomerInfo(any()) }
    }

    @ParameterizedTest
    @MethodSource("provideCachedAccountErrorModels")
    fun `GIVEN cached account AND customer info fails WHEN invoke THEN cached account with error is stored`(
        model: CachedAccountErrorModel,
    ) = runTest {
        // Arrange
        mockCachedAccount(model.cached)
        every { networkConnectionManager.isOnlineSync } returns model.isOnline
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns model.error.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(model.expected)
    }

    @Test
    fun `GIVEN cached account AND fetch throws WHEN invoke THEN cached account with unavailable error is stored`() =
        runTest {
            // Arrange
            mockCachedAccount(active())
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } throws IllegalStateException()

            // Act
            val actual = fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            assertThat(actual.isLeft()).isTrue()
            verifyStored(
                active().copy(
                    source = StatusSource.ONLY_CACHE,
                    error = MoneyAccountStatusValue.Error.Unavailable,
                ),
            )
        }

    @Test
    fun `GIVEN no cache AND fetch throws WHEN invoke THEN empty is stored`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } throws IllegalStateException()

        // Act
        val actual = fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        assertThat(actual.isLeft()).isTrue()
        verifyStored(MoneyAccountStatusValue.Empty)
    }

    @ParameterizedTest
    @MethodSource("provideCachedStatusModels")
    fun `GIVEN cached status AND summary request fails WHEN invoke THEN cached status or empty is stored`(
        model: CachedStatusModel,
    ) = runTest {
        // Arrange
        mockCachedAccount(model.cached)
        coEvery { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.REFRESH) } returns TangemPayApiError.Unspecified.left()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(model.expected)
    }

    @Test
    fun `GIVEN exposed device WHEN invoke THEN exposed device is stored without requests`() = runTest {
        // Arrange
        every { deviceSecurity.isRooted } returns true

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(
            usdValue = MoneyAccountStatusValue.Error.ExposedDevice,
            eurValue = MoneyAccountStatusValue.Error.ExposedDevice,
        )
        coVerify(exactly = 0) { getCustomerSummaryUseCase(any(), any()) }
    }

    @Test
    fun `GIVEN former customer without account WHEN invoke THEN empty is stored`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            state = CustomerInfo.State.FORMER,
        ).right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Empty)
    }

    @Test
    fun `GIVEN active product instance WHEN invoke THEN active account with balance is stored`() = runTest {
        // Arrange
        val balance = MoneyAccountStatusValue.Balance(
            cryptoAmount = BigDecimal.TEN,
            depositAddress = "0xdeposit",
            currencyCode = "USD",
            fiatRate = BigDecimal.ONE,
        )
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
        ).right()
        coEvery {
            getMoneyAccountBalanceUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD, cryptoCurrency)
        } returns balance.right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(
            MoneyAccountStatusValue.Account.Active(
                source = StatusSource.ACTUAL,
                cryptoCurrency = cryptoCurrency,
                balance = balance,
                customerId = CUSTOMER_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                error = null,
                isKycAdditionalInfoRequired = false,
            ),
        )
    }

    @Test
    fun `GIVEN active product instance WHEN invoke THEN contributions of the account currency are fetched`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
        ).right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        coVerify(exactly = 1) { contributionsFetcher.fetch(USER_WALLET_ID, cryptoCurrency) }
    }

    @Test
    fun `GIVEN active product instance AND balance failed WHEN invoke THEN active account without balance is stored`() =
        runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
                accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
            ).right()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(
                MoneyAccountStatusValue.Account.Active(
                    source = StatusSource.ACTUAL,
                    cryptoCurrency = cryptoCurrency,
                    balance = null,
                    customerId = CUSTOMER_ID,
                    productInstanceId = PRODUCT_INSTANCE_ID,
                    error = null,
                    isKycAdditionalInfoRequired = false,
                ),
            )
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN active product instance AND channels WHEN invoke THEN bank off-ramp availability is stored`(
        model: ChannelsModel,
    ) = runTest {
        // Arrange
        val balance = MoneyAccountStatusValue.Balance(
            cryptoAmount = BigDecimal.TEN,
            depositAddress = "0xdeposit",
            currencyCode = "USD",
            fiatRate = BigDecimal.ONE,
        )
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
        ).right()
        coEvery {
            getMoneyAccountBalanceUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD, cryptoCurrency)
        } returns balance.right()
        coEvery { onboardingRepository.fetchCustomerEligibility(USER_WALLET_ID) } returns model.channels

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(
            MoneyAccountStatusValue.Account.Active(
                source = StatusSource.ACTUAL,
                cryptoCurrency = cryptoCurrency,
                balance = balance,
                customerId = CUSTOMER_ID,
                productInstanceId = PRODUCT_INSTANCE_ID,
                isBankOfframpAvailable = model.expected,
                error = null,
                isKycAdditionalInfoRequired = false,
            ),
        )
    }

    @Test
    fun `GIVEN active instance AND active customer with kyc in progress WHEN invoke THEN active account with kyc additional info flag`() =
        runTest {
            // Arrange
            stubSummaryKycInProgress()
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
                accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
                kycStatus = KycStatus.PENDING,
            ).right()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(active(isKycAdditionalInfoRequired = true))
        }

    @Test
    fun `GIVEN summary kyc in progress AND customer info kyc approved WHEN invoke THEN customer info wins and account has no flag`() =
        runTest {
            // Arrange
            stubSummaryKycInProgress()
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
                accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
                kycStatus = KycStatus.APPROVED,
            ).right()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(active(isKycAdditionalInfoRequired = false))
        }

    @Test
    fun `GIVEN summary kyc in progress AND customer info kyc required WHEN invoke THEN customer info wins and account has no flag`() =
        runTest {
            // Arrange
            stubSummaryKycInProgress()
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
                accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
                kycStatus = KycStatus.REQUIRED,
            ).right()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(active(isKycAdditionalInfoRequired = false))
        }

    @Test
    fun `GIVEN only customer info has kyc request WHEN invoke THEN customer info wins`() =
        runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
                accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
                kycStatus = KycStatus.PENDING,
            ).right()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(active(isKycAdditionalInfoRequired = true))
        }

    @Test
    fun `GIVEN deactivated product instance WHEN invoke THEN empty is stored`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            accountStatus = CustomerInfo.ProductInstance.Status.DEACTIVATED,
        ).right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Empty)
    }

    @Test
    fun `GIVEN former customer with active account WHEN invoke THEN empty is stored`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
            state = CustomerInfo.State.FORMER,
        ).right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(MoneyAccountStatusValue.Empty)
    }

    @Test
    fun `GIVEN no account instance WHEN invoke THEN activating is stored`() = runTest {
        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(activating())
    }

    @Test
    fun `GIVEN account instance still provisioning WHEN invoke THEN activating is stored`() = runTest {
        // Arrange
        coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
            accountStatus = CustomerInfo.ProductInstance.Status.ACTIVATING,
        ).right()

        // Act
        fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        verifyStored(activating())
    }

    @Test
    fun `GIVEN the store fails WHEN invoke THEN the error is returned instead of being thrown`() = runTest {
        // Arrange
        coEvery { moneyAccountStatusesStore.store(any()) } throws IllegalStateException()

        // Act
        val actual = fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

        // Assert
        assertThat(actual.isLeft()).isTrue()
    }

    @Test
    fun `GIVEN active product instance WHEN invoke THEN statuses of all currencies are stored after one wallet check`() =
        runTest {
            // Arrange
            coEvery { onboardingRepository.getCustomerInfo(USER_WALLET_ID) } returns createCustomerInfo(
                accountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
            ).right()

            // Act
            fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID))

            // Assert
            verifyStored(active())
            coVerify(exactly = 1) { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) }
            coVerify(exactly = 1) { getCustomerSummaryUseCase(USER_WALLET_ID, CachePolicy.REFRESH) }
            coVerify(exactly = 1) { onboardingRepository.getCustomerInfo(USER_WALLET_ID) }
        }

    @Test
    fun `GIVEN fetch in flight WHEN invoke for the same wallet THEN it waits for that fetch without starting another`() =
        runTest {
            // Arrange
            val gate = CompletableDeferred<Unit>()
            coEvery { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) } coAnswers {
                gate.await()
                false.right()
            }
            val params = MoneyAccountStatusFetcher.Params(USER_WALLET_ID)

            // Act
            val first = async { fetcher.invoke(params) }
            val second = async { fetcher.invoke(params) }
            runCurrent()
            val isSecondCompletedBeforeFetchEnds = second.isCompleted
            gate.complete(Unit)
            val actual = awaitAll(first, second)

            // Assert
            assertThat(isSecondCompletedBeforeFetchEnds).isFalse()
            assertThat(actual).containsExactly(Unit.right(), Unit.right())
            coVerify(exactly = 1) { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) }
            verifyStored(MoneyAccountStatusValue.Empty)
        }

    @Test
    fun `GIVEN fetch in flight WHEN invoke for another wallet THEN both fetches run in parallel`() = runTest {
        // Arrange
        val gate = CompletableDeferred<Unit>()
        coEvery { onboardingRepository.hasTangemPayInWallet(any()) } coAnswers {
            gate.await()
            false.right()
        }

        // Act
        val first = async { fetcher.invoke(MoneyAccountStatusFetcher.Params(USER_WALLET_ID)) }
        val second = async { fetcher.invoke(MoneyAccountStatusFetcher.Params(OTHER_USER_WALLET_ID)) }
        runCurrent()

        // Assert
        coVerify(exactly = 1) { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) }
        coVerify(exactly = 1) { onboardingRepository.hasTangemPayInWallet(OTHER_USER_WALLET_ID) }
        gate.complete(Unit)
        awaitAll(first, second)
    }

    @Test
    fun `GIVEN previous fetch finished WHEN invoke for the same wallet THEN a new fetch starts`() = runTest {
        // Arrange
        coEvery { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) } returns false.right()
        val params = MoneyAccountStatusFetcher.Params(USER_WALLET_ID)

        // Act
        fetcher.invoke(params)
        fetcher.invoke(params)

        // Assert
        coVerify(exactly = 2) { onboardingRepository.hasTangemPayInWallet(USER_WALLET_ID) }
    }

    private suspend fun verifyStored(
        usdValue: MoneyAccountStatusValue,
        eurValue: MoneyAccountStatusValue = MoneyAccountStatusValue.Empty,
    ) {
        coVerify(exactly = 1) {
            moneyAccountStatusesStore.store(
                statuses = listOf(
                    AccountStatus.Money(
                        account = Account.Money(userWalletId = USER_WALLET_ID, currency = MoneyAccountCurrency.USD),
                        value = usdValue,
                    ),
                    AccountStatus.Money(
                        account = Account.Money(userWalletId = USER_WALLET_ID, currency = MoneyAccountCurrency.EUR),
                        value = eurValue,
                    ),
                ),
            )
        }
    }

    private fun mockCachedAccount(
        value: MoneyAccountStatusValue,
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ) {
        coEvery {
            moneyAccountStatusesStore.getSyncOrNull(USER_WALLET_ID, currency)
        } returns AccountStatus.Money(
            account = Account.Money(userWalletId = USER_WALLET_ID, currency = currency),
            value = value,
        )
    }

    private fun stubEurOpened() {
        coEvery { resolveMoneyAccountStatusFromSummaryUseCase(USER_WALLET_ID, summary, MoneyAccountCurrency.EUR) } returns null
        every { moneyAccountCurrencyFactory.create(USER_WALLET_ID, MoneyAccountCurrency.EUR) } returns eurCryptoCurrency
        coEvery { contributionsFetcher.fetch(USER_WALLET_ID, eurCryptoCurrency) } returns Unit
        coEvery {
            getMoneyAccountBalanceUseCase(USER_WALLET_ID, MoneyAccountCurrency.EUR, eurCryptoCurrency)
        } returns EUR_BALANCE.right()
    }

    private fun stubSummaryKycInProgress() {
        every { summary.customerStatus } returns CustomerSummary.CustomerStatus.ACTIVE
        every { summary.kycStatus } returns CustomerSummary.KycStatus.IN_PROGRESS
    }

    private fun active(isKycAdditionalInfoRequired: Boolean = false) = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = cryptoCurrency,
        balance = null,
        customerId = CUSTOMER_ID,
        productInstanceId = PRODUCT_INSTANCE_ID,
        error = null,
        isKycAdditionalInfoRequired = isKycAdditionalInfoRequired,
    )

    private fun eurActive() = MoneyAccountStatusValue.Account.Active(
        source = StatusSource.ACTUAL,
        cryptoCurrency = eurCryptoCurrency,
        balance = EUR_BALANCE,
        customerId = CUSTOMER_ID,
        productInstanceId = EUR_PRODUCT_INSTANCE_ID,
        error = null,
        isBankOfframpAvailable = true,
        isKycAdditionalInfoRequired = false,
    )

    private fun activating() = MoneyAccountStatusValue.Onboarding.Activating(
        source = StatusSource.ACTUAL,
        customerId = CUSTOMER_ID,
        step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
    )

    private fun createCustomerInfo(
        accountStatus: CustomerInfo.ProductInstance.Status? = null,
        eurAccountStatus: CustomerInfo.ProductInstance.Status? = null,
        state: CustomerInfo.State = CustomerInfo.State.ACTIVE,
        kycStatus: KycStatus = KycStatus.APPROVED,
    ) = CustomerInfo(
        customerId = CUSTOMER_ID,
        paymentAccount = null,
        productInstances = listOfNotNull(
            accountStatus?.let(::createAccountInstance),
            eurAccountStatus?.let(::createEurAccountInstance),
        ),
        cards = emptyList(),
        kycStatus = kycStatus,
        state = state,
        fiatBalance = null,
        tariffPlan = null,
    )

    private fun createAccountInstance(status: CustomerInfo.ProductInstance.Status) = CustomerInfo.ProductInstance(
        id = PRODUCT_INSTANCE_ID,
        cardId = "",
        frozenState = TangemPayCardFrozenState.Unfrozen,
        displayName = null,
        actualCardLimit = null,
        adminCardLimit = null,
        status = status,
        specificationDataType = CustomerInfo.ProductInstance.SpecificationDataType.ACCOUNT,
        paymentAccountType = CustomerInfo.ProductInstance.PaymentAccountType.COLLATERAL_BANKING_ACCOUNT,
        bankingAccountCurrency = null,
    )

    private fun createEurAccountInstance(status: CustomerInfo.ProductInstance.Status) =
        createAccountInstance(status).copy(
            id = EUR_PRODUCT_INSTANCE_ID,
            bankingAccountCurrency = CustomerInfo.ProductInstance.BankingAccountCurrency.EUR,
        )

    private fun provideEurOpenedAccountModels() = listOf(
        EurOpenedAccountModel(eurAccountStatus = CustomerInfo.ProductInstance.Status.ACTIVE, expected = eurActive()),
        EurOpenedAccountModel(eurAccountStatus = null, expected = activating()),
        EurOpenedAccountModel(
            eurAccountStatus = CustomerInfo.ProductInstance.Status.ACTIVATING,
            expected = activating(),
        ),
        EurOpenedAccountModel(
            eurAccountStatus = CustomerInfo.ProductInstance.Status.DEACTIVATED,
            expected = MoneyAccountStatusValue.Empty,
        ),
        EurOpenedAccountModel(
            eurAccountStatus = CustomerInfo.ProductInstance.Status.ACTIVE,
            state = CustomerInfo.State.FORMER,
            expected = MoneyAccountStatusValue.Empty,
        ),
    )

    private fun provideTestModels() = listOf(
        ChannelsModel(
            channels = listOf(
                TangemPayEligibilityType.VIRTUAL_ACCOUNT,
                TangemPayEligibilityType.BANK_OFFRAMP,
            ).right(),
            expected = true,
        ),
        ChannelsModel(channels = listOf(TangemPayEligibilityType.VIRTUAL_ACCOUNT).right(), expected = false),
        ChannelsModel(channels = TangemPayApiError.ServerUnavailable.left(), expected = null),
    )

    private fun provideCachedAccountErrorModels() = listOf(
        CachedAccountErrorModel(
            cached = active(),
            error = TangemPayApiError.RefreshTokenExpired,
            expected = active().copy(
                source = StatusSource.ONLY_CACHE,
                error = MoneyAccountStatusValue.Error.NotSynced,
            ),
        ),
        CachedAccountErrorModel(
            cached = active(),
            error = TangemPayApiError.RefreshTokenExpired,
            isOnline = false,
            expected = active().copy(
                source = StatusSource.ONLY_CACHE,
                error = MoneyAccountStatusValue.Error.Unavailable,
            ),
        ),
        CachedAccountErrorModel(
            cached = active(),
            error = TangemPayApiError.ServerUnavailable,
            expected = active().copy(
                source = StatusSource.ONLY_CACHE,
                error = MoneyAccountStatusValue.Error.Unavailable,
            ),
        ),
        CachedAccountErrorModel(
            cached = active(),
            error = TangemPayApiError.Unspecified,
            expected = active().copy(
                source = StatusSource.ONLY_CACHE,
                error = MoneyAccountStatusValue.Error.Unavailable,
            ),
        ),
        CachedAccountErrorModel(
            cached = active(isKycAdditionalInfoRequired = true),
            error = TangemPayApiError.ServerUnavailable,
            expected = active(isKycAdditionalInfoRequired = true).copy(
                source = StatusSource.ONLY_CACHE,
                error = MoneyAccountStatusValue.Error.Unavailable,
            ),
        ),
    )

    private fun provideCachedStatusModels() = listOf(
        CachedStatusModel(
            cached = activating(),
            expected = activating().copy(source = StatusSource.ONLY_CACHE),
        ),
        CachedStatusModel(
            cached = MoneyAccountStatusValue.Onboarding.NotStarted(source = StatusSource.ACTUAL, customerId = CUSTOMER_ID),
            expected = MoneyAccountStatusValue.Onboarding.NotStarted(
                source = StatusSource.ONLY_CACHE,
                customerId = CUSTOMER_ID,
            ),
        ),
        CachedStatusModel(
            cached = MoneyAccountStatusValue.Onboarding.Failed(
                source = StatusSource.ACTUAL,
                customerId = CUSTOMER_ID,
                reason = MoneyAccountStatusValue.Onboarding.Failed.Reason.TECHNICAL,
            ),
            expected = MoneyAccountStatusValue.Onboarding.Failed(
                source = StatusSource.ONLY_CACHE,
                customerId = CUSTOMER_ID,
                reason = MoneyAccountStatusValue.Onboarding.Failed.Reason.TECHNICAL,
            ),
        ),
        CachedStatusModel(cached = MoneyAccountStatusValue.Empty, expected = MoneyAccountStatusValue.Empty),
        CachedStatusModel(cached = MoneyAccountStatusValue.Error.Unavailable, expected = MoneyAccountStatusValue.Empty),
        CachedStatusModel(cached = MoneyAccountStatusValue.Error.NotSynced, expected = MoneyAccountStatusValue.Empty),
        CachedStatusModel(cached = MoneyAccountStatusValue.Error.ExposedDevice, expected = MoneyAccountStatusValue.Empty),
    )

    data class CachedStatusModel(
        val cached: MoneyAccountStatusValue,
        val expected: MoneyAccountStatusValue,
    )

    data class CachedAccountErrorModel(
        val cached: MoneyAccountStatusValue.Account,
        val error: TangemPayApiError,
        val isOnline: Boolean = true,
        val expected: MoneyAccountStatusValue.Account,
    )

    data class EurOpenedAccountModel(
        val eurAccountStatus: CustomerInfo.ProductInstance.Status?,
        val state: CustomerInfo.State = CustomerInfo.State.ACTIVE,
        val expected: MoneyAccountStatusValue,
    )

    data class ChannelsModel(
        val channels: Either<TangemPayApiError, List<TangemPayEligibilityType>>,
        val expected: Boolean?,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val OTHER_USER_WALLET_ID = UserWalletId("022")
        const val CUSTOMER_ID = "customer-1"
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val EUR_PRODUCT_INSTANCE_ID = "pi-eur-1"
        const val ORDER_ID = "order-1"
        val SEED_KEY = ByteArrayKey(byteArrayOf(1))
        val EUR_DERIVATION_PATH = DerivationPath("m/44'/60'/999997'/0/0")
        val EUR_BALANCE = MoneyAccountStatusValue.Balance(
            cryptoAmount = BigDecimal.TEN,
            depositAddress = "0xeurdeposit",
            currencyCode = "EUR",
            fiatRate = BigDecimal("1.08"),
        )
    }
}