package com.tangem.data.tangempay

import com.google.common.truth.Truth.assertThat
import com.tangem.data.tangempay.repository.TangemPayRequestPerformer
import com.tangem.data.tangempay.store.CashbackSummaryStore
import com.tangem.data.tangempay.store.PaymentAccountStatusesStore
import com.tangem.data.tangempay.store.TangemPayCustomerInfoStore
import com.tangem.data.tangempay.store.TangemPayCustomerSummaryStore
import com.tangem.data.tangempay.store.TangemPayStorage
import com.tangem.spend.datasource.tangempay.store.TangemPayTxHistoryItemsStore
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrdersStore
import com.tangem.domain.tangempay.repository.BankWithdrawAttemptStore
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import com.tangem.domain.tangempay.repository.TangemPayKycStore
import com.tangem.domain.tangempay.model.CustomerInfo
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.IOException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayUserWalletDataCleanerTest {

    private val paymentAccountStatusesStore: PaymentAccountStatusesStore = mockk()
    private val txHistoryItemsStore: TangemPayTxHistoryItemsStore = mockk()
    private val cashbackSummaryStore: CashbackSummaryStore = mockk()
    private val tangemPayStorage: TangemPayStorage = mockk()
    // A real store, so the assertions can look at what actually stayed in the cache
    private val customerInfoStore = TangemPayCustomerInfoStore()
    private val customerSummaryStore = TangemPayCustomerSummaryStore()
    private val requestPerformer: TangemPayRequestPerformer = mockk()
    private val orderPoller: OrderPoller = mockk()
    private val ordersStore: OrdersStore = mockk()
    private val bankWithdrawAttemptStore: BankWithdrawAttemptStore = mockk()
    private val moonpayWithdrawDraftStore: MoonpayWithdrawDraftStore = mockk()
    private val kycStore: TangemPayKycStore = mockk()

    private val cleaner = TangemPayUserWalletDataCleaner(
        paymentAccountStatusesStore = paymentAccountStatusesStore,
        txHistoryItemsStore = txHistoryItemsStore,
        cashbackSummaryStore = cashbackSummaryStore,
        tangemPayStorage = tangemPayStorage,
        customerInfoStore = customerInfoStore,
        customerSummaryStore = customerSummaryStore,
        requestPerformer = requestPerformer,
        orderPoller = orderPoller,
        ordersStore = ordersStore,
        bankWithdrawAttemptStore = bankWithdrawAttemptStore,
        moonpayWithdrawDraftStore = moonpayWithdrawDraftStore,
        kycStore = kycStore,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            paymentAccountStatusesStore,
            txHistoryItemsStore,
            cashbackSummaryStore,
            tangemPayStorage,
            requestPerformer,
            orderPoller,
            ordersStore,
            bankWithdrawAttemptStore,
            moonpayWithdrawDraftStore,
            kycStore,
        )
        customerInfoStore.clear()
        customerSummaryStore.clear()
        coEvery { paymentAccountStatusesStore.remove(any<List<UserWalletId>>()) } just Runs
        coEvery { txHistoryItemsStore.remove(any<List<String>>()) } just Runs
        coEvery { cashbackSummaryStore.remove(any()) } just Runs
        coEvery { tangemPayStorage.getCustomerWalletAddress(any()) } returns null
        coEvery { tangemPayStorage.clearAll(any(), any()) } just Runs
        coEvery { tangemPayStorage.clearIsTangemPayDeactivated(any()) } just Runs
        every { requestPerformer.removeCachedCustomerWalletAddresses(any()) } just Runs
        every { orderPoller.stopPolling(any()) } just Runs
        coEvery { ordersStore.clear(any()) } just Runs
        coEvery { bankWithdrawAttemptStore.clear(any()) } just Runs
        coEvery { moonpayWithdrawDraftStore.clear(any()) } just Runs
        coEvery { kycStore.clear(any()) } just Runs
    }

    @Test
    fun `GIVEN wallets WHEN clear THEN order polling stopped and stored orders cleared for each wallet`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        verify(exactly = 1) { orderPoller.stopPolling(listOf(WALLET_A, WALLET_B)) }
        coVerify(exactly = 1) { ordersStore.clear(WALLET_A) }
        coVerify(exactly = 1) { ordersStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN wallets WHEN clear THEN bank withdraw attempts cleared for each wallet`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { bankWithdrawAttemptStore.clear(WALLET_A) }
        coVerify(exactly = 1) { bankWithdrawAttemptStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN bank withdraw attempts cannot be cleared WHEN clear THEN the other stores are still cleared`() =
        runTest {
            // Arrange
            coEvery { bankWithdrawAttemptStore.clear(any()) } throws IOException("disk")

            // Act
            cleaner.clear(listOf(WALLET_A))

            // Assert
            coVerify(exactly = 1) { paymentAccountStatusesStore.remove(listOf(WALLET_A)) }
        }

    @Test
    fun `GIVEN wallets WHEN clear THEN MoonPay withdraw drafts cleared for each wallet`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { moonpayWithdrawDraftStore.clear(WALLET_A) }
        coVerify(exactly = 1) { moonpayWithdrawDraftStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN MoonPay withdraw drafts cannot be cleared WHEN clear THEN the kyc state is still cleared`() = runTest {
        // Arrange
        coEvery { moonpayWithdrawDraftStore.clear(any()) } throws IOException("disk")

        // Act
        cleaner.clear(listOf(WALLET_A))

        // Assert
        coVerify(exactly = 1) { kycStore.clear(WALLET_A) }
    }

    @Test
    fun `GIVEN wallets WHEN clear THEN kyc state cleared for each wallet`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { kycStore.clear(WALLET_A) }
        coVerify(exactly = 1) { kycStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN kyc state cannot be cleared WHEN clear THEN the other wallets and stores are still cleared`() =
        runTest {
            // Arrange
            coEvery { kycStore.clear(WALLET_A) } throws IOException("disk")

            // Act
            cleaner.clear(listOf(WALLET_A, WALLET_B))

            // Assert
            coVerify(exactly = 1) { ordersStore.clear(WALLET_B) }
            coVerify(exactly = 1) { kycStore.clear(WALLET_B) }
            coVerify(exactly = 1) { paymentAccountStatusesStore.remove(listOf(WALLET_A, WALLET_B)) }
        }

    @Test
    fun `GIVEN wallets WHEN clear THEN each store is cleared once with all ids in a single call`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { paymentAccountStatusesStore.remove(listOf(WALLET_A, WALLET_B)) }
        coVerify(exactly = 1) { txHistoryItemsStore.remove(listOf(WALLET_A.stringValue, WALLET_B.stringValue)) }
        coVerify(exactly = 1) { requestPerformer.removeCachedCustomerWalletAddresses(listOf(WALLET_A, WALLET_B)) }
    }

    @Test
    fun `GIVEN wallets WHEN clear THEN cached cashback summaries removed in a single call`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { cashbackSummaryStore.remove(listOf(WALLET_A, WALLET_B)) }
    }

    @Test
    fun `GIVEN cached customer info WHEN clear THEN only the removed wallets are dropped from the cache`() = runTest {
        // Arrange
        customerInfoStore.store(mapOf(WALLET_A to CUSTOMER_INFO, WALLET_B to CUSTOMER_INFO))

        // Act
        cleaner.clear(listOf(WALLET_A))

        // Assert
        assertThat(customerInfoStore.get().value.keys).containsExactly(WALLET_B)
    }

    @Test
    fun `GIVEN cached customer summary WHEN clear THEN only the removed wallets are dropped from the cache`() =
        runTest {
            // Arrange
            val entry = TangemPayCustomerSummaryStore.Entry(summary = mockk(), fetchedAt = 0)
            customerSummaryStore.store(mapOf(WALLET_A to entry, WALLET_B to entry))

            // Act
            cleaner.clear(listOf(WALLET_A))

            // Assert
            assertThat(customerSummaryStore.get().value.keys).containsExactly(WALLET_B)
        }

    @Test
    fun `GIVEN stored address WHEN clear THEN clearAll receives it and runs after the address is read`() = runTest {
        // Arrange
        coEvery { tangemPayStorage.getCustomerWalletAddress(WALLET_A) } returns ADDRESS

        // Act
        cleaner.clear(listOf(WALLET_A))

        // Assert
        coVerifyOrder {
            tangemPayStorage.getCustomerWalletAddress(WALLET_A)
            tangemPayStorage.clearAll(userWalletId = WALLET_A, customerWalletAddress = ADDRESS)
        }
    }

    @Test
    fun `GIVEN no stored address WHEN clear THEN clearAll is still called with a null address`() = runTest {
        // Arrange
        coEvery { tangemPayStorage.getCustomerWalletAddress(WALLET_A) } returns null

        // Act
        cleaner.clear(listOf(WALLET_A))

        // Assert
        coVerify(exactly = 1) { tangemPayStorage.clearAll(userWalletId = WALLET_A, customerWalletAddress = null) }
    }

    @Test
    fun `GIVEN wallets WHEN clear THEN the deactivated marker is dropped for every wallet`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { tangemPayStorage.clearIsTangemPayDeactivated(WALLET_A) }
        coVerify(exactly = 1) { tangemPayStorage.clearIsTangemPayDeactivated(WALLET_B) }
    }

    @Test
    fun `GIVEN several wallets WHEN clear THEN stored data is cleared for each of them`() = runTest {
        // Arrange
        coEvery { tangemPayStorage.getCustomerWalletAddress(WALLET_A) } returns ADDRESS
        coEvery { tangemPayStorage.getCustomerWalletAddress(WALLET_B) } returns OTHER_ADDRESS

        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { tangemPayStorage.clearAll(userWalletId = WALLET_A, customerWalletAddress = ADDRESS) }
        coVerify(exactly = 1) {
            tangemPayStorage.clearAll(userWalletId = WALLET_B, customerWalletAddress = OTHER_ADDRESS)
        }
    }

    @Test
    fun `GIVEN no wallets WHEN clear THEN nothing is read from the storage`() = runTest {
        // Act
        cleaner.clear(emptyList())

        // Assert
        coVerify(exactly = 0) { tangemPayStorage.getCustomerWalletAddress(any()) }
        coVerify(exactly = 0) { tangemPayStorage.clearAll(any(), any()) }
    }

    private companion object {
        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")
        val CUSTOMER_INFO: CustomerInfo = mockk()
        const val ADDRESS = "0xaddress_a"
        const val OTHER_ADDRESS = "0xaddress_b"
    }
}