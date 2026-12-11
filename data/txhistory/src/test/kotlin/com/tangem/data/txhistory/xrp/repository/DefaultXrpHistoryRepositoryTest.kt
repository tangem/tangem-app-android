package com.tangem.data.txhistory.xrp.repository

import androidx.room.withTransaction
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpPage
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.xrp.XrpFixtures
import com.tangem.data.txhistory.xrp.XrpFixtures.WALLET
import com.tangem.data.txhistory.xrp.converter.toRows
import com.tangem.domain.txhistory.models.XrpHistoryCursor
import com.tangem.domain.txhistory.models.XrpHistoryQuery
import com.tangem.domain.txhistory.models.XrpLoadState
import com.tangem.domain.txhistory.models.XrpTransactionsPage
import com.tangem.store.datasource.txhistory.xrp.db.XrpHistoryDatabase
import com.tangem.store.datasource.txhistory.xrp.db.dao.XrpHistoryDao
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpLoadStateEntity
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpTxEntity
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class DefaultXrpHistoryRepositoryTest {

    private val database: XrpHistoryDatabase = mockk()
    private val dao: XrpHistoryDao = mockk()
    private val provider: XrpAddressHistoryProvider = mockk()

    private val repository = DefaultXrpHistoryRepository(database = database, dao = dao)

    private val coin = MockCryptoCurrencyFactory().createCoin(Blockchain.XRP)
    private val network = coin.network
    private val query = XrpHistoryQuery(coin = coin, address = WALLET)

    @BeforeEach
    fun setUp() {
        clearMocks(database, dao, provider)
        mockkStatic("androidx.room.RoomDatabaseKt")
        val block = slot<suspend () -> Any?>()
        coEvery { database.withTransaction(capture(block)) } coAnswers { block.captured.invoke() }
        coEvery { dao.upsertLoadState(any()) } just Runs
        coEvery { dao.upsertTransactions(any()) } just Runs
        coEvery { dao.upsertNodes(any()) } just Runs
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadTransactionsPage {

        @Test
        fun `GIVEN a page WHEN load THEN the transactions and the nodes of the wallet are upserted under the wallet`() =
            runTest {
                // Arrange
                val stored = slot<List<XrpTxEntity>>()
                coEvery { provider.getTransactionsPage(WALLET, "100:5") } returns Result.Success(
                    XrpPage(
                        transactions = listOf(
                            XrpFixtures.transaction(
                                hash = "A",
                                ledgerIndex = 400L,
                                nodes = listOf(
                                    XrpFixtures.accountModified(WALLET, "1000000", "2000000"),
                                    XrpFixtures.accountModified(XrpFixtures.OTHER, "5", "4"),
                                ),
                            ),
                            XrpFixtures.transaction(hash = "B", ledgerIndex = 300L),
                        ),
                        nextMarker = "300:1",
                    ),
                )
                coEvery { dao.upsertTransactions(capture(stored)) } just Runs

                // Act
                val actual = repository.loadTransactionsPage(provider, network, WALLET, "100:5")

                // Assert
                assertThat(actual).isEqualTo(
                    XrpLoadedPage(
                        transactions = listOf(
                            XrpLoadedTransaction("A", ledgerIndex = 400L, timestampSeconds = UNIX_SECONDS),
                            XrpLoadedTransaction("B", ledgerIndex = 300L, timestampSeconds = UNIX_SECONDS),
                        ),
                        nextMarker = "300:1",
                    ),
                )
                assertThat(stored.captured.map { Triple(it.blockchain, it.address, it.hash) }).containsExactly(
                    Triple(BLOCKCHAIN, WALLET, "A"),
                    Triple(BLOCKCHAIN, WALLET, "B"),
                ).inOrder()
                coVerify(exactly = 1) { dao.upsertNodes(match { it.size == 1 && it.single().hash == "A" }) }
            }

        @Test
        fun `GIVEN a page with more behind WHEN load THEN the state of the list goes on from the marker with the page`() =
            runTest {
                // Arrange
                coEvery { provider.getTransactionsPage(WALLET, null) } returns Result.Success(
                    XrpPage(listOf(XrpFixtures.transaction(ledgerIndex = 400L)), nextMarker = "400:5"),
                )

                // Act
                repository.loadTransactionsPage(provider, network, WALLET, marker = null)

                // Assert
                coVerifyOrder {
                    database.withTransaction(any<suspend () -> Any?>())
                    dao.upsertTransactions(any())
                    dao.upsertLoadState(
                        XrpLoadStateEntity(
                            blockchain = BLOCKCHAIN,
                            address = WALLET,
                            nextMarker = "400:5",
                            isCompleted = false,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN the last page WHEN load THEN the list is completed`() = runTest {
            // Arrange
            coEvery { provider.getTransactionsPage(WALLET, "10:5") } returns Result.Success(
                XrpPage(transactions = emptyList(), nextMarker = null),
            )

            // Act
            val actual = repository.loadTransactionsPage(provider, network, WALLET, "10:5")

            // Assert
            assertThat(actual.nextMarker).isNull()
            coVerify(exactly = 1) {
                dao.upsertLoadState(
                    XrpLoadStateEntity(blockchain = BLOCKCHAIN, address = WALLET, nextMarker = null, isCompleted = true),
                )
            }
        }

        @Test
        fun `GIVEN a transaction that came without a hash WHEN load THEN it is left out and the list still goes on`() =
            runTest {
                // Arrange
                coEvery { provider.getTransactionsPage(WALLET, null) } returns Result.Success(
                    XrpPage(
                        transactions = listOf(
                            XrpFixtures.transaction(hash = "A", ledgerIndex = 400L),
                            XrpFixtures.transaction(hash = null, ledgerIndex = 300L),
                        ),
                        nextMarker = "300:1",
                    ),
                )

                // Act
                val actual = repository.loadTransactionsPage(provider, network, WALLET, null)

                // Assert
                assertThat(actual.transactions.map { it.hash }).containsExactly("A")
                assertThat(actual.nextMarker).isEqualTo("300:1")
            }

        @Test
        fun `GIVEN a page WHEN load THEN the oldest time of the page is its smallest Unix time`() = runTest {
            // Arrange
            coEvery { provider.getTransactionsPage(WALLET, null) } returns Result.Success(
                XrpPage(
                    transactions = listOf(
                        XrpFixtures.transaction(hash = "A", date = 200L),
                        XrpFixtures.transaction(hash = "B", date = 100L),
                        XrpFixtures.transaction(hash = "C", date = null),
                    ),
                    nextMarker = null,
                ),
            )

            // Act
            val actual = repository.loadTransactionsPage(provider, network, WALLET, null)

            // Assert
            assertThat(actual.oldestTimestampSeconds).isEqualTo(100L + 946_684_800L)
        }

        @Test
        fun `GIVEN a failing provider WHEN load THEN its failure is thrown and nothing is stored`() = runTest {
            // Arrange
            val error = BlockchainSdkError.CustomError("rate limit")
            coEvery { provider.getTransactionsPage(WALLET, null) } returns Result.Failure(error)

            // Act
            val actual = runCatching { repository.loadTransactionsPage(provider, network, WALLET, marker = null) }

            // Assert
            assertThat(actual.exceptionOrNull()).isSameInstanceAs(error)
            coVerify(exactly = 0) { dao.upsertTransactions(any()) }
            coVerify(exactly = 0) { dao.upsertLoadState(any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetLoadState {

        @Test
        fun `GIVEN a stored state WHEN getLoadState THEN it is read by the account`() = runTest {
            // Arrange
            coEvery { dao.getLoadState(BLOCKCHAIN, WALLET) } returns XrpLoadStateEntity(
                blockchain = BLOCKCHAIN,
                address = WALLET,
                nextMarker = "10:5",
                isCompleted = false,
            )

            // Act
            val actual = repository.getLoadState(network, WALLET)

            // Assert
            assertThat(actual).isEqualTo(XrpLoadState.InProgress("10:5"))
        }

        @Test
        fun `GIVEN no state WHEN getLoadState THEN the list is not started`() = runTest {
            // Arrange
            coEvery { dao.getLoadState(BLOCKCHAIN, WALLET) } returns null

            // Act
            val actual = repository.getLoadState(network, WALLET)

            // Assert
            assertThat(actual).isEqualTo(XrpLoadState.NotStarted)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetTransactionsPage {

        @Test
        fun `GIVEN more ledgers than the limit WHEN getTransactionsPage THEN the window ends at the limit and the next starts`() =
            runTest {
                // Arrange
                coEvery { dao.getLedgers(BLOCKCHAIN, WALLET, Long.MAX_VALUE, 3) } returns listOf(500L, 400L, 300L)
                stubRead(fromLedger = 400L, toLedger = Long.MAX_VALUE, hashes = listOf("a", "b"))

                // Act
                val actual = repository.getTransactionsPage(query, cursor = null, limit = 2)

                // Assert
                assertThat(actual.transactions.map { it.hash }).containsExactly("a", "b")
                assertThat(actual.nextCursor).isEqualTo(XrpHistoryCursor(toLedgerIndex = 300L))
            }

        @Test
        fun `GIVEN a cursor WHEN getTransactionsPage THEN the window starts at the cursor ledger`() = runTest {
            // Arrange
            coEvery { dao.getLedgers(BLOCKCHAIN, WALLET, 300L, 3) } returns listOf(300L, 200L)
            stubRead(fromLedger = 200L, toLedger = 300L, hashes = listOf("c"))

            // Act
            val actual = repository.getTransactionsPage(query, XrpHistoryCursor(300L), limit = 2)

            // Assert
            assertThat(actual).isEqualTo(XrpTransactionsPage(transactions = actual.transactions, nextCursor = null))
            assertThat(actual.transactions.map { it.hash }).containsExactly("c")
        }

        @Test
        fun `GIVEN nothing stored WHEN getTransactionsPage THEN the page is empty and the last`() = runTest {
            // Arrange
            coEvery { dao.getLedgers(BLOCKCHAIN, WALLET, Long.MAX_VALUE, 11) } returns emptyList()

            // Act
            val actual = repository.getTransactionsPage(query, cursor = null, limit = 10)

            // Assert
            assertThat(actual).isEqualTo(XrpTransactionsPage(transactions = emptyList(), nextCursor = null))
        }

        @Test
        fun `GIVEN a limit below one WHEN getTransactionsPage THEN it is refused`() = runTest {
            // Act
            val actual = runCatching { repository.getTransactionsPage(query, cursor = null, limit = 0) }

            // Assert
            assertThat(actual.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetTransactions {

        @Test
        fun `GIVEN stored transactions WHEN getTransactions THEN the whole history is read in one database transaction`() =
            runTest {
                // Arrange
                stubRead(fromLedger = 0L, toLedger = Long.MAX_VALUE, hashes = listOf("a", "b"))

                // Act
                val actual = repository.getTransactions(query)

                // Assert
                assertThat(actual.map { it.hash }).containsExactly("a", "b").inOrder()
                coVerify(exactly = 1) { database.withTransaction(any<suspend () -> Any?>()) }
            }
    }

    @Nested
    inner class ClearAll {

        @Test
        fun `GIVEN stored history WHEN clearAll THEN every table is cleared`() {
            // Arrange
            every { database.clearAllTables() } just Runs

            // Act
            repository.clearAll()

            // Assert
            verify(exactly = 1) { database.clearAllTables() }
        }
    }

    private fun stubRead(fromLedger: Long, toLedger: Long, hashes: List<String>) {
        val rows = hashes.mapIndexed { index, hash ->
            XrpFixtures.transaction(hash = hash, ledgerIndex = 1_000L - index)
        }.toRows(blockchain = BLOCKCHAIN, address = WALLET)
        coEvery { dao.getTransactions(BLOCKCHAIN, WALLET, fromLedger, toLedger) } returns rows.map { it.tx }
        coEvery { dao.getNodes(BLOCKCHAIN, WALLET, fromLedger, toLedger) } returns rows.flatMap { it.nodes }
    }

    private companion object {
        val BLOCKCHAIN = Blockchain.XRP.id
        const val UNIX_SECONDS = XrpFixtures.RIPPLE_SECONDS + 946_684_800L
    }
}