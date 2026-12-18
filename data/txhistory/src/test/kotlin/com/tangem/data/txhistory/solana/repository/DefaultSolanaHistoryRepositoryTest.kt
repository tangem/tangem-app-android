package com.tangem.data.txhistory.solana.repository

import androidx.room.withTransaction
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaPage
import com.tangem.blockchain.transactionhistory.blockchains.solana.network.SolanaAddressTransaction
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.solana.SolanaFixtures
import com.tangem.data.txhistory.solana.SolanaFixtures.OTHER
import com.tangem.data.txhistory.solana.SolanaFixtures.TOKEN_ACCOUNT
import com.tangem.data.txhistory.solana.SolanaFixtures.WALLET
import com.tangem.data.txhistory.solana.converter.toRows
import com.tangem.domain.txhistory.models.SolanaHistoryCursor
import com.tangem.domain.txhistory.models.SolanaHistoryQuery
import com.tangem.domain.txhistory.models.SolanaLoadState
import com.tangem.domain.txhistory.models.SolanaTransactionsPage
import com.tangem.store.datasource.txhistory.solana.db.SolanaHistoryDatabase
import com.tangem.store.datasource.txhistory.solana.db.dao.SolanaHistoryDao
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaLoadStateEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTxEntity
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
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

internal class DefaultSolanaHistoryRepositoryTest {

    private val database: SolanaHistoryDatabase = mockk()
    private val dao: SolanaHistoryDao = mockk()
    private val provider: SolanaAddressHistoryProvider = mockk()

    private val repository = DefaultSolanaHistoryRepository(database = database, dao = dao)

    private val coin = MockCryptoCurrencyFactory().createCoin(Blockchain.Solana)
    private val network = coin.network
    private val query = SolanaHistoryQuery(coin = coin, address = WALLET, tokens = emptySet(), sentMints = emptySet())

    @BeforeEach
    fun setUp() {
        clearMocks(database, dao, provider)
        mockkStatic("androidx.room.RoomDatabaseKt")
        val block = slot<suspend () -> Any?>()
        coEvery { database.withTransaction(capture(block)) } coAnswers { block.captured.invoke() }
        coEvery { dao.upsertLoadState(any()) } just Runs
        coEvery { dao.upsertTransactions(any()) } just Runs
        coEvery { dao.upsertAccounts(any()) } just Runs
        coEvery { dao.upsertInstructions(any()) } just Runs
        coEvery { dao.upsertTokenBalances(any()) } just Runs
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadTransactionsPage {

        @Test
        fun `GIVEN a page WHEN load THEN the transactions and their parts are upserted under the wallet`() = runTest {
            // Arrange
            val stored = slot<List<SolanaTxEntity>>()
            coEvery { provider.getTransactionsPage(TOKEN_ACCOUNT, "10:5", null) } returns Result.Success(
                SolanaPage(
                    transactions = listOf(
                        SolanaFixtures.transaction(signature = "a", slot = 400),
                        SolanaFixtures.transaction(signature = "b", slot = 300),
                    ),
                    nextPaginationToken = "300:1",
                ),
            )
            coEvery { dao.upsertTransactions(capture(stored)) } just Runs

            // Act
            val actual = repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, "10:5", null)

            // Assert
            assertThat(actual).isEqualTo(
                SolanaLoadedPage(
                    transactions = listOf(
                        SolanaLoadedTransaction("a", slot = 400, timestampSeconds = SolanaFixtures.TIME_SECONDS),
                        SolanaLoadedTransaction("b", slot = 300, timestampSeconds = SolanaFixtures.TIME_SECONDS),
                    ),
                    nextPaginationToken = "300:1",
                ),
            )
            assertThat(stored.captured.map { Triple(it.blockchain, it.address, it.signature) }).containsExactly(
                Triple(BLOCKCHAIN, WALLET, "a"),
                Triple(BLOCKCHAIN, WALLET, "b"),
            ).inOrder()
            coVerify(exactly = 1) { dao.upsertAccounts(match { it.size == 4 }) }
            coVerify(exactly = 1) { dao.upsertInstructions(match { it.size == 2 }) }
        }

        @Test
        fun `GIVEN a period start WHEN load THEN the provider is asked for the page from it`() = runTest {
            // Arrange
            coEvery { provider.getTransactionsPage(WALLET, "10:5", FROM_SECONDS) } returns Result.Success(
                SolanaPage(transactions = emptyList(), nextPaginationToken = null),
            )

            // Act
            repository.loadTransactionsPage(provider, network, WALLET, WALLET, "10:5", FROM_SECONDS)

            // Assert
            coVerify(exactly = 1) { provider.getTransactionsPage(WALLET, "10:5", FROM_SECONDS) }
        }

        @Test
        fun `GIVEN a page with more behind WHEN load THEN the state of that list goes on from the token with the page`() =
            runTest {
                // Arrange
                coEvery { provider.getTransactionsPage(TOKEN_ACCOUNT, null, null) } returns Result.Success(
                    SolanaPage(listOf(SolanaFixtures.transaction(slot = 400)), nextPaginationToken = "400:5"),
                )

                // Act
                repository.loadTransactionsPage(
                    provider, network, WALLET, TOKEN_ACCOUNT, paginationToken = null, fromTimeSeconds = null,
                )

                // Assert
                coVerifyOrder {
                    database.withTransaction(any<suspend () -> Any?>())
                    dao.upsertTransactions(any())
                    dao.upsertLoadState(
                        SolanaLoadStateEntity(
                            blockchain = BLOCKCHAIN,
                            address = WALLET,
                            sourceAccount = TOKEN_ACCOUNT,
                            nextPaginationToken = "400:5",
                            isCompleted = false,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN the last page WHEN load THEN the list is completed`() = runTest {
            // Arrange
            coEvery { provider.getTransactionsPage(WALLET, "10:5", null) } returns Result.Success(
                SolanaPage(transactions = emptyList(), nextPaginationToken = null),
            )

            // Act
            val actual = repository.loadTransactionsPage(provider, network, WALLET, WALLET, "10:5", null)

            // Assert
            assertThat(actual.nextPaginationToken).isNull()
            coVerify(exactly = 1) {
                dao.upsertLoadState(
                    SolanaLoadStateEntity(
                        blockchain = BLOCKCHAIN,
                        address = WALLET,
                        sourceAccount = WALLET,
                        nextPaginationToken = null,
                        isCompleted = true,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN a transaction that came without a body WHEN load THEN it is left out and the list still goes on`() =
            runTest {
                // Arrange
                coEvery { provider.getTransactionsPage(WALLET, null, null) } returns Result.Success(
                    SolanaPage(
                        transactions = listOf(
                            SolanaFixtures.transaction(signature = "a", slot = 400),
                            SolanaFixtures.transaction(signature = "b", slot = 300, meta = null),
                        ),
                        nextPaginationToken = "300:1",
                    ),
                )

                // Act
                val actual = repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null)

                // Assert
                assertThat(actual.transactions.map { it.signature }).containsExactly("a")
                assertThat(actual.nextPaginationToken).isEqualTo("300:1")
            }

        @Test
        fun `GIVEN a failing provider WHEN load THEN its failure is thrown and nothing is stored`() = runTest {
            // Arrange
            val error = BlockchainSdkError.CustomError("rate limit")
            coEvery { provider.getTransactionsPage(WALLET, null, null) } returns Result.Failure(error)

            // Act
            val actual = runCatching {
                repository.loadTransactionsPage(
                    provider, network, WALLET, WALLET, paginationToken = null, fromTimeSeconds = null,
                )
            }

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
        fun `GIVEN a stored state of a list WHEN getLoadState THEN it is read by the wallet and the account`() = runTest {
            // Arrange
            coEvery { dao.getLoadState(BLOCKCHAIN, WALLET, TOKEN_ACCOUNT) } returns SolanaLoadStateEntity(
                blockchain = BLOCKCHAIN,
                address = WALLET,
                sourceAccount = TOKEN_ACCOUNT,
                nextPaginationToken = "10:5",
                isCompleted = false,
            )

            // Act
            val actual = repository.getLoadState(network, WALLET, TOKEN_ACCOUNT)

            // Assert
            assertThat(actual).isEqualTo(SolanaLoadState.InProgress("10:5"))
        }

        @Test
        fun `GIVEN no state WHEN getLoadState THEN the list is not started`() = runTest {
            // Arrange
            coEvery { dao.getLoadState(BLOCKCHAIN, WALLET, WALLET) } returns null

            // Act
            val actual = repository.getLoadState(network, WALLET, WALLET)

            // Assert
            assertThat(actual).isEqualTo(SolanaLoadState.NotStarted)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetTransactionsPage {

        @Test
        fun `GIVEN more slots than the limit WHEN getTransactionsPage THEN the window ends at the limit and the next starts`() =
            runTest {
                // Arrange
                coEvery { dao.getSlots(BLOCKCHAIN, WALLET, Long.MAX_VALUE, 3) } returns listOf(500L, 400L, 300L)
                stubRead(fromSlot = 400L, toSlot = Long.MAX_VALUE, signatures = listOf("a", "b"))

                // Act
                val actual = repository.getTransactionsPage(query, cursor = null, limit = 2)

                // Assert
                assertThat(actual.transactions.map { it.signature }).containsExactly("a", "b")
                assertThat(actual.nextCursor).isEqualTo(SolanaHistoryCursor(toSlot = 300L))
            }

        @Test
        fun `GIVEN a cursor WHEN getTransactionsPage THEN the window starts at the cursor slot`() = runTest {
            // Arrange
            coEvery { dao.getSlots(BLOCKCHAIN, WALLET, 300L, 3) } returns listOf(300L, 200L)
            stubRead(fromSlot = 200L, toSlot = 300L, signatures = listOf("c"))

            // Act
            val actual = repository.getTransactionsPage(query, SolanaHistoryCursor(300L), limit = 2)

            // Assert
            assertThat(actual).isEqualTo(SolanaTransactionsPage(transactions = actual.transactions, nextCursor = null))
            assertThat(actual.transactions.map { it.signature }).containsExactly("c")
        }

        @Test
        fun `GIVEN nothing stored WHEN getTransactionsPage THEN the page is empty and the last`() = runTest {
            // Arrange
            coEvery { dao.getSlots(BLOCKCHAIN, WALLET, Long.MAX_VALUE, 11) } returns emptyList()

            // Act
            val actual = repository.getTransactionsPage(query, cursor = null, limit = 10)

            // Assert
            assertThat(actual).isEqualTo(SolanaTransactionsPage(transactions = emptyList(), nextCursor = null))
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
                stubRead(fromSlot = 0L, toSlot = Long.MAX_VALUE, signatures = listOf("a", "b"))

                // Act
                val actual = repository.getTransactions(query)

                // Assert
                assertThat(actual.map { it.signature }).containsExactly("a", "b").inOrder()
                coVerify(exactly = 1) { database.withTransaction(any<suspend () -> Any?>()) }
            }
    }

    @Nested
    inner class TokensOfTheUser {

        private val usdc = MockCryptoCurrencyFactory().createToken(Blockchain.Solana, contractAddress = USDC_MINT)

        @Test
        fun `GIVEN tokens somebody sent WHEN getTransactions THEN only those the user has or sent himself stay`() =
            runTest {
                // Arrange
                stubTransactions(
                    received(signature = "added", mint = USDC_MINT),
                    received(signature = "sent-before", mint = SENT_MINT),
                    received(signature = "spam", mint = SPAM_MINT),
                )

                // Act
                val actual = repository.getTransactions(query.copy(tokens = setOf(usdc), sentMints = setOf(SENT_MINT)))

                // Assert
                assertThat(actual.map { it.signature }).containsExactly("added", "sent-before")
            }

        @Test
        fun `GIVEN an unknown token in a transaction the wallet signed WHEN getTransactions THEN it stays whole`() =
            runTest {
                // Arrange
                stubTransactions(received(signature = "signed", mint = SPAM_MINT, isSigner = true))

                // Act
                val actual = repository.getTransactions(query)

                // Assert
                assertThat(actual.single().postTokenBalances.map { it.mint }).containsExactly(SPAM_MINT)
            }

        @Test
        fun `GIVEN an unknown token that came with SOL WHEN getTransactions THEN it stays`() = runTest {
            // Arrange
            stubTransactions(received(signature = "with-sol", mint = SPAM_MINT, solAfter = 2_000L))

            // Act
            val actual = repository.getTransactions(query)

            // Assert
            assertThat(actual.map { it.signature }).containsExactly("with-sol")
        }

        @Test
        fun `GIVEN a transaction that changed nothing of the wallet WHEN getTransactions THEN it is not touched`() =
            runTest {
                // Arrange
                stubTransactions(
                    SolanaFixtures.transaction(
                        signature = "named-only",
                        accountKeys = listOf(SolanaFixtures.accountKey(OTHER, isSigner = true)),
                        meta = SolanaFixtures.meta(preBalances = listOf(5L), postBalances = listOf(4L)),
                    ),
                )

                // Act
                val actual = repository.getTransactions(query)

                // Assert
                assertThat(actual.map { it.signature }).containsExactly("named-only")
            }

        private fun received(signature: String, mint: String, isSigner: Boolean = false, solAfter: Long = SOL_BEFORE,) =
            SolanaFixtures.transaction(
            signature = signature,
            accountKeys = listOf(
                SolanaFixtures.accountKey(OTHER, isSigner = true),
                SolanaFixtures.accountKey(WALLET, isSigner = isSigner),
                SolanaFixtures.accountKey(TOKEN_ACCOUNT),
            ),
            meta = SolanaFixtures.meta(
                preBalances = listOf(9_000L, SOL_BEFORE, 0L),
                postBalances = listOf(4_000L, solAfter, 0L),
                postTokenBalances = listOf(SolanaFixtures.tokenBalance(accountIndex = 2, amount = "400", mint = mint)),
            ),
        )

        private fun stubTransactions(vararg transactions: SolanaAddressTransaction) {
            val rows = transactions.toList().toRows(blockchain = BLOCKCHAIN, address = WALLET)
            coEvery { dao.getTransactions(BLOCKCHAIN, WALLET, 0L, Long.MAX_VALUE) } returns rows.map { it.tx }
            coEvery { dao.getAccounts(BLOCKCHAIN, WALLET, 0L, Long.MAX_VALUE) } returns rows.flatMap { it.accounts }
            coEvery { dao.getInstructions(BLOCKCHAIN, WALLET, 0L, Long.MAX_VALUE) } returns
                rows.flatMap { it.instructions }
            coEvery { dao.getTokenBalances(BLOCKCHAIN, WALLET, 0L, Long.MAX_VALUE) } returns
                rows.flatMap { it.tokenBalances }
        }
    }

    @Nested
    inner class GetSentMints {

        @Test
        fun `GIVEN transactions the wallet signed WHEN getSentMints THEN the mints it had less of after any of them`() =
            runTest {
                // Arrange
                coEvery { dao.getSignedTokenBalances(BLOCKCHAIN, WALLET) } returns
                    balances(signature = "sent", mint = SENT_MINT, before = "1000", after = "400") +
                    balances(signature = "received-back", mint = SENT_MINT, before = "400", after = "5000") +
                    balances(signature = "bought", mint = USDC_MINT, before = "0", after = "7")

                // Act
                val actual = repository.getSentMints(network, WALLET)

                // Assert
                assertThat(actual).containsExactly(SENT_MINT)
            }

        private fun balances(signature: String, mint: String, before: String, after: String) = listOf(
                SolanaFixtures.transaction(
                    signature = signature,
                    meta = SolanaFixtures.meta(
                        preTokenBalances = listOf(SolanaFixtures.tokenBalance(1, amount = before, mint = mint)),
                        postTokenBalances = listOf(SolanaFixtures.tokenBalance(1, amount = after, mint = mint)),
                    ),
                ),
            ).toRows(blockchain = BLOCKCHAIN, address = WALLET).flatMap { it.tokenBalances }
    }

    @Nested
    inner class ClearAll {

        @Test
        fun `GIVEN stored history WHEN clearAll THEN every table is cleared`() {
            // Arrange
            io.mockk.every { database.clearAllTables() } just Runs

            // Act
            repository.clearAll()

            // Assert
            verify(exactly = 1) { database.clearAllTables() }
        }
    }

    private fun stubRead(fromSlot: Long, toSlot: Long, signatures: List<String>) {
        val rows = signatures.mapIndexed { index, signature ->
            SolanaFixtures.transaction(signature = signature, slot = 1_000L - index)
        }.toRows(blockchain = BLOCKCHAIN, address = WALLET)
        coEvery { dao.getTransactions(BLOCKCHAIN, WALLET, fromSlot, toSlot) } returns rows.map { it.tx }
        coEvery { dao.getAccounts(BLOCKCHAIN, WALLET, fromSlot, toSlot) } returns rows.flatMap { it.accounts }
        coEvery { dao.getInstructions(BLOCKCHAIN, WALLET, fromSlot, toSlot) } returns rows.flatMap { it.instructions }
        coEvery { dao.getTokenBalances(BLOCKCHAIN, WALLET, fromSlot, toSlot) } returns rows.flatMap { it.tokenBalances }
    }

    private companion object {
        val BLOCKCHAIN = Blockchain.Solana.id
        const val FROM_SECONDS = 1_787_052_699L
        const val SOL_BEFORE = 1_000L
        const val USDC_MINT = SolanaFixtures.MINT
        const val SENT_MINT = "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn"
        const val SPAM_MINT = "ZBCNpuD7YMXzTHB2fhGkGi78MNsHGLRXUhRewNRm9RU"
    }
}