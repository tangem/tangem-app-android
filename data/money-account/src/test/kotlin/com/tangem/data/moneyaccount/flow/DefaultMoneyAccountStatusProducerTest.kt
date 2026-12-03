package com.tangem.data.moneyaccount.flow

import com.google.common.truth.Truth.assertThat
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.data.moneyaccount.contribution.MoneyAccountContributionsResolver
import com.tangem.data.moneyaccount.store.MoneyAccountStatusesStore
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency.USD
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusProducer
import com.tangem.test.core.getEmittedValues
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class DefaultMoneyAccountStatusProducerTest {

    private val moneyAccountStatusesStore: MoneyAccountStatusesStore = mockk()
    private val contributionsResolver: MoneyAccountContributionsResolver = mockk()
    private val networkConnectionManager: NetworkConnectionManager = mockk()
    private val isOnline = MutableStateFlow(true)
    private val storedStatus = MutableStateFlow<AccountStatus.Money?>(null)

    private val producer = DefaultMoneyAccountStatusProducer(
        params = MoneyAccountStatusProducer.Params(USER_WALLET_ID, USD),
        flowProducerTools = mockk(),
        moneyAccountStatusesStore = moneyAccountStatusesStore,
        contributionsResolver = contributionsResolver,
        networkConnectionManager = networkConnectionManager,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(moneyAccountStatusesStore, contributionsResolver, networkConnectionManager)
        isOnline.value = true
        storedStatus.value = moneyStatus(CACHED_VALUE)
        every { moneyAccountStatusesStore.get(USER_WALLET_ID, USD) } returns storedStatus
        every { networkConnectionManager.isOnline } returns isOnline
        every { contributionsResolver.withContributions(USER_WALLET_ID, any()) } answers { flowOf(secondArg()) }
    }

    @Test
    fun `GIVEN network is online WHEN produce THEN emits the stored status as is`() = runTest {
        // Act
        val emitted = getEmittedValues(producer.produce())
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(moneyStatus(CACHED_VALUE))
    }

    @Test
    fun `GIVEN network is lost WHEN produce THEN emits the account marked as only cache`() = runTest {
        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(moneyStatus(CACHED_VALUE), moneyStatus(ONLY_CACHE_VALUE)).inOrder()
    }

    @Test
    fun `GIVEN network is lost and restored WHEN store emits nothing new THEN account stays only cache`() = runTest {
        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()
        isOnline.value = true
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(moneyStatus(CACHED_VALUE), moneyStatus(ONLY_CACHE_VALUE)).inOrder()
    }

    @Test
    fun `GIVEN network is lost and restored WHEN store emits a new status THEN emits it as is`() = runTest {
        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()
        isOnline.value = true
        runCurrent()
        storedStatus.value = moneyStatus(REFRESHED_VALUE)
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(
            moneyStatus(CACHED_VALUE),
            moneyStatus(ONLY_CACHE_VALUE),
            moneyStatus(REFRESHED_VALUE),
        ).inOrder()
    }

    @Test
    fun `GIVEN network is lost WHEN store emits a new status THEN emits it marked as only cache`() = runTest {
        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()
        storedStatus.value = moneyStatus(REFRESHED_VALUE)
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(
            moneyStatus(CACHED_VALUE),
            moneyStatus(ONLY_CACHE_VALUE),
            moneyStatus(REFRESHED_VALUE.copy(source = StatusSource.ONLY_CACHE)),
        ).inOrder()
    }

    @Test
    fun `GIVEN onboarding status WHEN network is lost THEN emits it marked as only cache`() = runTest {
        // Arrange
        val activating = MoneyAccountStatusValue.Onboarding.Activating(
            source = StatusSource.ACTUAL,
            customerId = CUSTOMER_ID,
            step = MoneyAccountStatusValue.Onboarding.Activating.Step.ISSUING,
        )
        storedStatus.value = moneyStatus(activating)

        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(
            moneyStatus(activating),
            moneyStatus(activating.copy(source = StatusSource.ONLY_CACHE)),
        ).inOrder()
    }

    @Test
    fun `GIVEN empty status WHEN network is lost THEN emits it as is`() = runTest {
        // Arrange
        storedStatus.value = null

        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(moneyStatus(MoneyAccountStatusValue.Empty))
    }

    @Test
    fun `GIVEN contributions re-emit after network is restored WHEN produce THEN account stays only cache`() =
        runTest {
            // Arrange
            val contributedValue = MutableStateFlow<MoneyAccountStatusValue>(CACHED_VALUE)
            every { contributionsResolver.withContributions(USER_WALLET_ID, any()) } answers {
                val value = secondArg<MoneyAccountStatusValue>()
                if (value.source == StatusSource.ONLY_CACHE) flowOf(value) else contributedValue
            }

            // Act
            val emitted = getEmittedValues(producer.produce())
            isOnline.value = false
            runCurrent()
            isOnline.value = true
            runCurrent()
            contributedValue.value = REFRESHED_VALUE
            runCurrent()

            // Assert
            assertThat(emitted).containsExactly(moneyStatus(CACHED_VALUE), moneyStatus(ONLY_CACHE_VALUE)).inOrder()
        }

    private fun moneyStatus(value: MoneyAccountStatusValue) = AccountStatus.Money(
        account = Account.Money(userWalletId = USER_WALLET_ID, currency = USD),
        value = value,
    )

    private companion object {
        const val CUSTOMER_ID = "customer_id"
        val USER_WALLET_ID = UserWalletId("011")
        val CRYPTO_CURRENCY: CryptoCurrency.Token = mockk()

        val CACHED_VALUE = MoneyAccountStatusValue.Account.Active(
            source = StatusSource.ACTUAL,
            cryptoCurrency = CRYPTO_CURRENCY,
            balance = null,
            customerId = CUSTOMER_ID,
            productInstanceId = "product_instance_id",
            error = null,
            isKycAdditionalInfoRequired = false,
        )
        val ONLY_CACHE_VALUE = CACHED_VALUE.copy(source = StatusSource.ONLY_CACHE)
        val REFRESHED_VALUE = CACHED_VALUE.copy(productInstanceId = "refreshed_product_instance_id")
    }
}