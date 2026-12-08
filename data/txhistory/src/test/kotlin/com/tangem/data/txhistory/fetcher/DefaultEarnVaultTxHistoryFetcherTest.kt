package com.tangem.data.txhistory.fetcher

import com.google.common.truth.Truth.assertThat
import arrow.core.left
import arrow.core.right
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.repository.EarnVaultHistorySyncer
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.mock.MockAccounts
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultEarnVaultTxHistoryFetcherTest {

    private val syncer: EarnVaultHistorySyncer = mockk()
    private val repository: EarnVaultRepository = mockk()
    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val featureToggles: TxHistoryFeatureToggles = mockk()

    private val currency: CryptoCurrency = MockCryptoCurrencyFactory().ethereum
    private val market = MockEarnVault.createMarket(networkId = currency.network.rawId)

    @BeforeEach
    fun setup() {
        clearMocks(syncer, repository, walletManagersFacade, featureToggles)
        every { featureToggles.isEarnVaultHistoryEnabled } returns true
        every { repository.marketsFlow() } returns flowOf(listOf(market))
        coEvery { walletManagersFacade.getDefaultAddress(WALLET_ID, currency.network) } returns ADDRESS
        coEvery { syncer.sync(any(), any(), any(), any()) } returns Unit.right()
        coEvery { syncer.refreshTransaction(any(), any(), any(), any(), any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN toggle off WHEN TokenDetailsOpen THEN syncer, markets and address are not touched`() = runTest {
        // Arrange
        every { featureToggles.isEarnVaultHistoryEnabled } returns false
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsOpen(WALLET_ID, currency, modelScope = this))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { syncer.sync(any(), any(), any(), any()) }
        verify(exactly = 0) { repository.marketsFlow() }
        coVerify(exactly = 0) { repository.updateMarkets() }
        coVerify(exactly = 0) { walletManagersFacade.getDefaultAddress(any(), any()) }
    }

    @Test
    fun `GIVEN market on network WHEN TokenDetailsPTR THEN syncs network and address`() = runTest {
        // Arrange
        val otherNetworkMarket = MockEarnVault.createMarket(vaultId = "other", networkId = "arbitrum-one")
        every { repository.marketsFlow() } returns flowOf(listOf(market, otherNetworkMarket))
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsPTR(WALLET_ID, currency, modelScope = this))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { syncer.sync(WALLET_ID, "ethereum", "0xaaa", listOf(market)) }
    }

    @Test
    fun `GIVEN markets not read yet WHEN TokenDetailsOpen THEN markets are updated and synced`() = runTest {
        // Arrange
        every { repository.marketsFlow() } returnsMany listOf(flowOf(null), flowOf(listOf(market)))
        coEvery { repository.updateMarkets() } returns Unit.right()
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsOpen(WALLET_ID, currency, modelScope = this))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { repository.updateMarkets() }
        coVerify(exactly = 1) { syncer.sync(WALLET_ID, "ethereum", "0xaaa", listOf(market)) }
    }

    @Test
    fun `GIVEN no market on currency network WHEN TokenDetailsOpen THEN syncer is not called`() = runTest {
        // Arrange
        every { repository.marketsFlow() } returns flowOf(
            listOf(MockEarnVault.createMarket(networkId = "arbitrum-one")),
        )
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsOpen(WALLET_ID, currency, modelScope = this))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { syncer.sync(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no address WHEN TokenDetailsOpen THEN syncer is not called`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getDefaultAddress(WALLET_ID, currency.network) } returns null
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsOpen(WALLET_ID, currency, modelScope = this))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { syncer.sync(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN sync in progress for same key WHEN trigger again THEN one sync`() = runTest {
        // Arrange
        coEvery { syncer.sync(any(), any(), any(), any()) } coAnswers {
            delay(SLOW_SYNC_MILLIS)
            Unit.right()
        }
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsOpen(WALLET_ID, currency, modelScope = this))
        runCurrent()
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsPTR(WALLET_ID, currency, modelScope = this))
        runCurrent()

        // Assert
        coVerify(exactly = 1) { syncer.sync(any(), any(), any(), any()) }
        advanceUntilIdle()
    }

    @Test
    fun `GIVEN sync fails WHEN TokenDetailsOpen THEN sync is retried`() = runTest {
        // Arrange
        coEvery { syncer.sync(any(), any(), any(), any()) } returns IllegalStateException("offline").left()
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsOpen(WALLET_ID, currency, modelScope = this))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 4) { syncer.sync(WALLET_ID, "ethereum", "0xaaa", listOf(market)) }
    }

    @Test
    fun `GIVEN withdrawal push WHEN fetch THEN re-reads its operation by id`() = runTest {
        // Arrange
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(pushTrigger())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { syncer.refreshTransaction(WALLET_ID, "ethereum", "0xaaa", listOf(market), TX_ID) }
        coVerify(exactly = 0) { syncer.sync(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN sync in progress WHEN withdrawal push THEN its operation is re-read after the sync`() = runTest {
        // Arrange
        coEvery { syncer.sync(any(), any(), any(), any()) } coAnswers {
            delay(SLOW_SYNC_MILLIS)
            Unit.right()
        }
        var refreshedAtMillis: Long? = null
        coEvery { syncer.refreshTransaction(any(), any(), any(), any(), any()) } coAnswers {
            refreshedAtMillis = testScheduler.currentTime
            Unit.right()
        }
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(TxHistoryFetchTrigger.TokenDetailsOpen(WALLET_ID, currency, modelScope = this))
        runCurrent()
        fetcher.invoke(pushTrigger())
        advanceUntilIdle()

        // Assert
        assertThat(refreshedAtMillis).isEqualTo(SLOW_SYNC_MILLIS)
    }

    @Test
    fun `GIVEN re-read fails WHEN withdrawal push THEN it is not retried`() = runTest {
        // Arrange
        coEvery {
            syncer.refreshTransaction(any(), any(), any(), any(), any())
        } returns IllegalStateException("not found").left()
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(pushTrigger())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { syncer.refreshTransaction(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN no market on currency network WHEN withdrawal push THEN nothing is read`() = runTest {
        // Arrange
        every { repository.marketsFlow() } returns flowOf(listOf(MockEarnVault.createMarket(networkId = "base")))
        val fetcher = createFetcher(createUtils())

        // Act
        fetcher.invoke(pushTrigger())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { syncer.refreshTransaction(any(), any(), any(), any(), any()) }
    }

    private fun pushTrigger() = TxHistoryFetchTrigger.EarnVaultTransactionPush(
        walletId = WALLET_ID,
        currency = currency,
        transactionId = TX_ID,
    )

    private fun TestScope.createUtils(): DefaultTxHistoryFetcherUtils = DefaultTxHistoryFetcherUtils(
        appScope = TestAppCoroutineScope(testScope = this),
        analyticsEventHandler = mockk(relaxed = true),
        analyticsExceptionHandler = mockk(relaxed = true),
    )

    private fun createFetcher(utils: DefaultTxHistoryFetcherUtils) = DefaultEarnVaultTxHistoryFetcher(
        walletId = WALLET_ID,
        utils = utils,
        syncer = syncer,
        repository = repository,
        walletManagersFacade = walletManagersFacade,
        featureToggles = featureToggles,
    )

    private companion object {
        val WALLET_ID: UserWalletId = MockAccounts.userWalletId
        const val ADDRESS = "0xAAA"
        const val SLOW_SYNC_MILLIS = 10_000L
        const val TX_ID = "9b2e4c1a-5d3f-4a7b-8c6e-1f2d3a4b5c6d"
    }
}