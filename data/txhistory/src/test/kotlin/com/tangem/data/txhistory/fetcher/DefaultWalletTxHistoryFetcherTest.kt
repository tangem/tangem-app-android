package com.tangem.data.txhistory.fetcher

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.test.mock.MockAccounts
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.test.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultWalletTxHistoryFetcherTest {

    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    private val expressFetcherFactory: DefaultExpressTxHistoryFetcher.Factory = mockk()
    private val expressFetcher: DefaultExpressTxHistoryFetcher = mockk(relaxed = true)
    private val jointOperationFetcherFactory: DefaultJointOperationTxHistoryFetcher.Factory = mockk()
    private val jointOperationFetcher: DefaultJointOperationTxHistoryFetcher = mockk(relaxed = true)
    private val earnVaultFetcherFactory: DefaultEarnVaultTxHistoryFetcher.Factory = mockk()
    private val earnVaultFetcher: DefaultEarnVaultTxHistoryFetcher = mockk(relaxed = true)

    private val accountListFlow = MutableStateFlow(WITH_JOINT_ACCOUNT)

    private val currency: CryptoCurrency = MockCryptoCurrencyFactory().ethereum

    @BeforeEach
    fun setup() {
        clearMocks(
            singleAccountListSupplier,
            expressFetcherFactory,
            expressFetcher,
            jointOperationFetcherFactory,
            jointOperationFetcher,
            earnVaultFetcherFactory,
            earnVaultFetcher,
        )
        accountListFlow.value = WITH_JOINT_ACCOUNT
        every { singleAccountListSupplier(WALLET_ID) } returns accountListFlow
        every { expressFetcherFactory.create(WALLET_ID) } returns expressFetcher
        every { jointOperationFetcherFactory.create(WALLET_ID) } returns jointOperationFetcher
        every { earnVaultFetcherFactory.create(WALLET_ID) } returns earnVaultFetcher
    }

    @Test
    fun `creates a single express fetcher for the whole wallet`() = runTest {
        // Act
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Assert
        assertThat(fetcher.expressFetcher).isEqualTo(expressFetcher)
        verify(exactly = 1) { expressFetcherFactory.create(WALLET_ID) }
    }

    @Test
    fun `routes token details trigger to the express fetcher`() = runTest {
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        val trigger = TxHistoryFetchTrigger.TokenDetailsPTR(
            walletId = WALLET_ID,
            currency = currency,
            modelScope = this,
        )
        fetcher.invoke(trigger)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { expressFetcher.invoke(trigger) }
    }

    @Test
    fun `routes wallet selected trigger to the express fetcher`() = runTest {
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        val trigger = TxHistoryFetchTrigger.WalletSelected(walletId = WALLET_ID)
        fetcher.invoke(trigger)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { expressFetcher.invoke(trigger) }
    }

    @Test
    fun `close cancels scope and closes the express fetcher`() = runTest {
        val utils = createUtils()
        val fetcher = createFetcher(utils)
        advanceUntilIdle()

        // Act
        fetcher.close()

        // Assert
        verify(exactly = 1) { expressFetcher.close() }
        assertThat(utils.fetcherScope.coroutineContext.job.isActive).isFalse()
    }

    @Test
    fun `GIVEN joint account WHEN created THEN joint operation fetcher created once`() = runTest {
        // Act
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Assert
        assertThat(fetcher.jointOperationFetcher).isEqualTo(jointOperationFetcher)
        verify(exactly = 1) { jointOperationFetcherFactory.create(WALLET_ID) }
    }

    @Test
    fun `GIVEN no joint accounts WHEN created THEN joint operation fetcher not created`() = runTest {
        // Arrange
        accountListFlow.value = WITHOUT_JOINT_ACCOUNT

        // Act
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Assert
        assertThat(fetcher.jointOperationFetcher).isNull()
        verify(exactly = 0) { jointOperationFetcherFactory.create(any()) }
    }

    @Test
    fun `GIVEN no joint accounts WHEN joint account added THEN joint operation fetcher created`() = runTest {
        // Arrange
        accountListFlow.value = WITHOUT_JOINT_ACCOUNT
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        accountListFlow.value = WITH_JOINT_ACCOUNT
        advanceUntilIdle()

        // Assert
        assertThat(fetcher.jointOperationFetcher).isEqualTo(jointOperationFetcher)
        verify(exactly = 1) { jointOperationFetcherFactory.create(WALLET_ID) }
    }

    @Test
    fun `GIVEN joint account WHEN it is removed THEN joint operation fetcher closed and cleared`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        accountListFlow.value = WITHOUT_JOINT_ACCOUNT
        advanceUntilIdle()

        // Assert
        assertThat(fetcher.jointOperationFetcher).isNull()
        verify(exactly = 1) { jointOperationFetcher.close() }
    }

    @Test
    fun `GIVEN no joint accounts WHEN joint history poll THEN nothing is routed`() = runTest {
        // Arrange
        accountListFlow.value = WITHOUT_JOINT_ACCOUNT
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.JointHistoryPoll(walletId = WALLET_ID))
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { jointOperationFetcher.invoke(any()) }
        verify(exactly = 0) { expressFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN token details trigger WHEN invoke THEN routed to the joint operation fetcher too`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()
        val trigger = TxHistoryFetchTrigger.TokenDetailsOpen(
            walletId = WALLET_ID,
            currency = currency,
            modelScope = this,
        )

        // Act
        fetcher.invoke(trigger)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { expressFetcher.invoke(trigger) }
        verify(exactly = 1) { jointOperationFetcher.invoke(trigger) }
    }

    @Test
    fun `GIVEN joint history poll WHEN invoke THEN routed to the joint operation fetcher only`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()
        val trigger = TxHistoryFetchTrigger.JointHistoryPoll(walletId = WALLET_ID)

        // Act
        fetcher.invoke(trigger)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { jointOperationFetcher.invoke(trigger) }
        verify(exactly = 0) { expressFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN wallet fetcher WHEN close THEN joint operation fetcher closed`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        fetcher.close()

        // Assert
        verify(exactly = 1) { jointOperationFetcher.close() }
    }

    @Test
    fun `GIVEN token details trigger WHEN invoke THEN routed to the earn vault fetcher`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()
        val trigger = TxHistoryFetchTrigger.TokenDetailsOpen(
            walletId = WALLET_ID,
            currency = currency,
            modelScope = this,
        )

        // Act
        fetcher.invoke(trigger)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { earnVaultFetcher.invoke(trigger) }
    }

    @Test
    fun `GIVEN wallet selected trigger WHEN invoke THEN not routed to the earn vault fetcher`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.WalletSelected(walletId = WALLET_ID))
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { earnVaultFetcher.invoke(any()) }
    }

    @Test
    fun `GIVEN wallet fetcher WHEN close THEN earn vault fetcher closed`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())
        advanceUntilIdle()

        // Act
        fetcher.close()

        // Assert
        verify(exactly = 1) { earnVaultFetcher.close() }
    }

    private fun TestScope.createUtils(): DefaultTxHistoryFetcherUtils = DefaultTxHistoryFetcherUtils(
        appScope = TestAppCoroutineScope(testScope = this),
        analyticsEventHandler = mockk(relaxed = true),
        analyticsExceptionHandler = mockk(relaxed = true),
    )

    private fun createFetcher(utils: DefaultTxHistoryFetcherUtils) = DefaultWalletTxHistoryFetcher(
        walletId = WALLET_ID,
        utils = utils,
        singleAccountListSupplier = singleAccountListSupplier,
        expressTxHistoryFetcher = expressFetcherFactory,
        jointOperationTxHistoryFetcher = jointOperationFetcherFactory,
        earnVaultTxHistoryFetcher = earnVaultFetcherFactory,
    )

    private companion object {
        val WALLET_ID: UserWalletId = MockAccounts.userWalletId
        val WITHOUT_JOINT_ACCOUNT: AccountList = MockAccounts.createAccountList(activeAccounts = 1)
        val WITH_JOINT_ACCOUNT: AccountList = MockAccounts.createAccountList(
            activeAccounts = 1,
            jointAccounts = 1,
        )
    }
}