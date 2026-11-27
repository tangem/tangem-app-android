package com.tangem.data.tangempay.flow

import com.google.common.truth.Truth.assertThat
import com.tangem.core.local.connection.NetworkConnectionManager
import com.tangem.data.tangempay.store.PaymentAccountStatusesStore
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.tangempay.flow.PaymentAccountStatusProducer
import com.tangem.domain.tangempay.usecase.order.ApplyActiveOrdersUseCase
import com.tangem.test.core.getEmittedValues
import com.tangem.test.mock.MockAccounts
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

internal class DefaultPaymentAccountStatusProducerTest {

    private val paymentAccountStatusesStore: PaymentAccountStatusesStore = mockk()
    private val applyActiveOrdersUseCase: ApplyActiveOrdersUseCase = mockk()
    private val networkConnectionManager: NetworkConnectionManager = mockk()

    private val producer = DefaultPaymentAccountStatusProducer(
        params = PaymentAccountStatusProducer.Params(MockAccounts.userWalletId),
        flowProducerTools = mockk(),
        paymentAccountStatusesStore = paymentAccountStatusesStore,
        applyActiveOrdersUseCase = applyActiveOrdersUseCase,
        networkConnectionManager = networkConnectionManager,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            paymentAccountStatusesStore,
            applyActiveOrdersUseCase,
            networkConnectionManager,
        )
        every { paymentAccountStatusesStore.get(MockAccounts.userWalletId) } returns flowOf(CACHED_STATUS)
        every { networkConnectionManager.isOnline } returns flowOf(true)
        every { applyActiveOrdersUseCase(MockAccounts.userWalletId, any()) } answers { secondArg() }
    }

    @Test
    fun `GIVEN active orders WHEN produce THEN emits the status with active orders applied`() = runTest {
        // Arrange
        every { applyActiveOrdersUseCase(MockAccounts.userWalletId, any()) } returns flowOf(STATUS_WITH_ORDERS)

        // Act
        val emitted = getEmittedValues(producer.produce())
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(STATUS_WITH_ORDERS)
    }

    @Test
    fun `GIVEN network is lost WHEN produce THEN emits the status marked as only cache`() = runTest {
        // Arrange
        val isOnline = MutableStateFlow(true)
        every { networkConnectionManager.isOnline } returns isOnline

        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(CACHED_STATUS, ONLY_CACHE_STATUS).inOrder()
    }

    @Test
    fun `GIVEN network is lost and restored WHEN store emits nothing new THEN status stays only cache`() = runTest {
        // Arrange
        val isOnline = MutableStateFlow(true)
        every { networkConnectionManager.isOnline } returns isOnline

        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()
        isOnline.value = true
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(CACHED_STATUS, ONLY_CACHE_STATUS).inOrder()
    }

    @Test
    fun `GIVEN network is lost and restored WHEN store emits a new status THEN emits it as is`() = runTest {
        // Arrange
        val isOnline = MutableStateFlow(true)
        val storedStatus = MutableStateFlow<AccountStatus.Payment?>(CACHED_STATUS)
        every { networkConnectionManager.isOnline } returns isOnline
        every { paymentAccountStatusesStore.get(MockAccounts.userWalletId) } returns storedStatus

        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()
        isOnline.value = true
        runCurrent()
        storedStatus.value = REFRESHED_STATUS
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(CACHED_STATUS, ONLY_CACHE_STATUS, REFRESHED_STATUS).inOrder()
    }

    @Test
    fun `GIVEN network is lost WHEN store emits a new status THEN emits it marked as only cache`() = runTest {
        // Arrange
        val isOnline = MutableStateFlow(true)
        val storedStatus = MutableStateFlow<AccountStatus.Payment?>(CACHED_STATUS)
        every { networkConnectionManager.isOnline } returns isOnline
        every { paymentAccountStatusesStore.get(MockAccounts.userWalletId) } returns storedStatus

        // Act
        val emitted = getEmittedValues(producer.produce())
        isOnline.value = false
        runCurrent()
        storedStatus.value = REFRESHED_STATUS
        runCurrent()

        // Assert
        assertThat(emitted).containsExactly(
            CACHED_STATUS,
            ONLY_CACHE_STATUS,
            MockAccounts.createPaymentAccountStatus(customerId = "cust_2", source = StatusSource.ONLY_CACHE),
        ).inOrder()
    }

    private companion object {
        val CACHED_STATUS = MockAccounts.createPaymentAccountStatus()
        val ONLY_CACHE_STATUS = MockAccounts.createPaymentAccountStatus(source = StatusSource.ONLY_CACHE)
        val REFRESHED_STATUS = MockAccounts.createPaymentAccountStatus(customerId = "cust_2")
        val STATUS_WITH_ORDERS = CACHED_STATUS.copy(value = PaymentAccountStatusValue.Empty)
    }
}