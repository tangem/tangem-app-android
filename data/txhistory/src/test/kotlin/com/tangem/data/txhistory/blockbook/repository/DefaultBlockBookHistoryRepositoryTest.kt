package com.tangem.data.txhistory.blockbook.repository

import androidx.room.withTransaction
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.network.blockbook.network.responses.GetAddressResponse
import com.tangem.blockchain.transactionhistory.blockchains.blockbook.BlockBookAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.blockbook.BlockBookPage
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.blockbook.BlockBookFixtures
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.ADDRESS
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.EXTRA
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.OTHER
import com.tangem.data.txhistory.blockbook.converter.BlockBookTxRows
import com.tangem.data.txhistory.blockbook.converter.toRows
import com.tangem.data.txhistory.type.GaslessFees
import com.tangem.domain.txhistory.models.BlockBookHistoryCursor
import com.tangem.domain.txhistory.models.BlockBookHistoryQuery
import com.tangem.domain.txhistory.models.BlockBookLoadState
import com.tangem.domain.txhistory.models.BlockBookTransactionsPage
import com.tangem.store.datasource.txhistory.SentTokenTransfer
import com.tangem.store.datasource.txhistory.blockbook.db.BlockBookHistoryDatabase
import com.tangem.store.datasource.txhistory.blockbook.db.dao.BlockBookHistoryDao
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookLoadStateEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTxEntity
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

internal class DefaultBlockBookHistoryRepositoryTest {

    private val database: BlockBookHistoryDatabase = mockk()
    private val dao: BlockBookHistoryDao = mockk()
    private val provider: BlockBookAddressHistoryProvider = mockk()

    private val repository = DefaultBlockBookHistoryRepository(database = database, dao = dao)

    private val factory = MockCryptoCurrencyFactory()
    private val network = factory.ethereum.network
    private val query = BlockBookHistoryQuery(
        coin = factory.ethereum,
        address = ADDRESS,
        tokens = emptySet(),
        sentContracts = emptySet(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(database, dao, provider)
        mockkStatic("androidx.room.RoomDatabaseKt")
        val block = slot<suspend () -> Any?>()
        coEvery { database.withTransaction(capture(block)) } coAnswers { block.captured.invoke() }
        coEvery { dao.upsertLoadState(any()) } just Runs
        coEvery { dao.upsertTransactions(any()) } just Runs
        coEvery { dao.upsertInputs(any()) } just Runs
        coEvery { dao.upsertOutputs(any()) } just Runs
        coEvery { dao.upsertTokenTransfers(any()) } just Runs
        coEvery { dao.upsertInternalTransfers(any()) } just Runs
        coEvery { dao.upsertTronVotes(any()) } just Runs
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadTransactionsPage {

        @Test
        fun `GIVEN a page WHEN load THEN the transactions and their parts are upserted and the stored page is returned`() =
            runTest {
                // Arrange
                val stored = slot<List<BlockBookTxEntity>>()
                val inputs = slot<List<BlockBookInputEntity>>()
                coEvery { provider.getTransactionsPage(ADDRESS, 2) } returns Result.Success(
                    BlockBookPage(
                        transactions = listOf(
                            BlockBookFixtures.transaction(txid = "0xa", blockHeight = 400),
                            BlockBookFixtures.transaction(txid = "0xb", blockHeight = 300),
                        ),
                        nextPage = 3,
                    ),
                )
                coEvery { dao.upsertTransactions(capture(stored)) } just Runs
                coEvery { dao.upsertInputs(capture(inputs)) } just Runs

                // Act
                val actual = repository.loadTransactionsPage(provider, network, ADDRESS, page = 2)

                // Assert
                assertThat(actual).isEqualTo(
                    BlockBookLoadedPage(
                        transactions = listOf(
                            BlockBookLoadedTransaction("0xa", blockHeight = 400L, timestampSeconds = TIME_SECONDS),
                            BlockBookLoadedTransaction("0xb", blockHeight = 300L, timestampSeconds = TIME_SECONDS),
                        ),
                        nextPage = 3,
                    ),
                )
                assertThat(stored.captured.map { Triple(it.blockchain, it.address, it.txid) }).containsExactly(
                    Triple(BLOCKCHAIN, ADDRESS, "0xa"),
                    Triple(BLOCKCHAIN, ADDRESS, "0xb"),
                ).inOrder()
                assertThat(inputs.captured.map { it.txid }).containsExactly("0xa", "0xb").inOrder()
            }

        @Test
        fun `GIVEN the third page WHEN load THEN the places of its transactions go on from two thousand`() = runTest {
            // Arrange
            val stored = slot<List<BlockBookTxEntity>>()
            coEvery { provider.getTransactionsPage(ADDRESS, 3) } returns Result.Success(
                BlockBookPage(
                    transactions = listOf(
                        BlockBookFixtures.transaction(txid = "0xa", blockHeight = 400),
                        BlockBookFixtures.transaction(txid = "0xb", blockHeight = 400),
                    ),
                    nextPage = null,
                ),
            )
            coEvery { dao.upsertTransactions(capture(stored)) } just Runs

            // Act
            repository.loadTransactionsPage(provider, network, ADDRESS, page = 3)

            // Assert
            assertThat(stored.captured.map { it.listPosition }).containsExactly(2_000, 2_001).inOrder()
        }

        @Test
        fun `GIVEN additional addresses WHEN load THEN their transfers are stored with those of the address`() =
            runTest {
                // Arrange
                val stored = slot<List<BlockBookTokenTransferEntity>>()
                coEvery { provider.getTransactionsPage(ADDRESS, null) } returns Result.Success(
                    BlockBookPage(
                        transactions = listOf(
                            BlockBookFixtures.transaction(
                                blockHeight = 400,
                                tokenTransfers = listOf(
                                    BlockBookFixtures.tokenTransfer(from = OTHER, to = EXTRA),
                                    BlockBookFixtures.tokenTransfer(from = OTHER, to = "0xstranger"),
                                ),
                            ),
                        ),
                        nextPage = null,
                    ),
                )
                coEvery { dao.upsertTokenTransfers(capture(stored)) } just Runs

                // Act
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    page = null,
                    additionalAddresses = listOf(EXTRA),
                )

                // Assert
                assertThat(stored.captured.map { it.position }).containsExactly(0)
            }

        @Test
        fun `GIVEN a page with more behind WHEN load THEN the state goes on from the next page with the page`() =
            runTest {
                // Arrange
                coEvery { provider.getTransactionsPage(ADDRESS, null) } returns Result.Success(
                    BlockBookPage(listOf(BlockBookFixtures.transaction(blockHeight = 400)), nextPage = 2),
                )

                // Act
                repository.loadTransactionsPage(provider, network, ADDRESS, page = null)

                // Assert
                coVerifyOrder {
                    database.withTransaction(any<suspend () -> Any?>())
                    dao.upsertTransactions(any())
                    dao.upsertLoadState(
                        BlockBookLoadStateEntity(
                            blockchain = BLOCKCHAIN,
                            address = ADDRESS,
                            nextPage = 2,
                            isCompleted = false,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN the list is exhausted WHEN load THEN the state is completed`() = runTest {
            // Arrange
            coEvery { provider.getTransactionsPage(ADDRESS, 5) } returns Result.Success(
                BlockBookPage(listOf(BlockBookFixtures.transaction(blockHeight = 10)), nextPage = null),
            )

            // Act
            val actual = repository.loadTransactionsPage(provider, network, ADDRESS, page = 5)

            // Assert
            assertThat(actual.nextPage).isNull()
            coVerify(exactly = 1) {
                dao.upsertLoadState(
                    BlockBookLoadStateEntity(BLOCKCHAIN, ADDRESS, nextPage = null, isCompleted = true),
                )
            }
        }

        @Test
        fun `GIVEN a page with an unconfirmed transaction WHEN load THEN it is neither stored nor returned`() = runTest {
            // Arrange
            val stored = slot<List<BlockBookTxEntity>>()
            coEvery { provider.getTransactionsPage(ADDRESS, null) } returns Result.Success(
                BlockBookPage(
                    transactions = listOf(
                        BlockBookFixtures.transaction(txid = "pending", blockHeight = -1),
                        BlockBookFixtures.transaction(txid = "mined", blockHeight = 10),
                    ),
                    nextPage = null,
                ),
            )
            coEvery { dao.upsertTransactions(capture(stored)) } just Runs

            // Act
            val actual = repository.loadTransactionsPage(provider, network, ADDRESS, page = null)

            // Assert
            assertThat(stored.captured.map { it.txid }).containsExactly("mined")
            assertThat(actual.transactions.map { it.txid }).containsExactly("mined")
        }

        @Test
        fun `GIVEN the provider fails WHEN load THEN its error is thrown and nothing is stored`() = runTest {
            // Arrange
            val error = BlockchainSdkError.CustomError("no network")
            coEvery { provider.getTransactionsPage(ADDRESS, null) } returns Result.Failure(error)

            // Act
            val actual = runCatching { repository.loadTransactionsPage(provider, network, ADDRESS, page = null) }

            // Assert
            assertThat(actual.exceptionOrNull()).isSameInstanceAs(error)
            coVerify(exactly = 0) { dao.upsertTransactions(any()) }
            coVerify(exactly = 0) { dao.upsertLoadState(any()) }
        }
    }

    @Nested
    inner class GetLoadState {

        @Test
        fun `GIVEN no row WHEN getLoadState THEN the list is not started`() = runTest {
            // Arrange
            coEvery { dao.getLoadState(BLOCKCHAIN, ADDRESS) } returns null

            // Act
            val actual = repository.getLoadState(network, ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(BlockBookLoadState.NotStarted)
        }

        @Test
        fun `GIVEN a row in progress WHEN getLoadState THEN it goes on from its next page`() = runTest {
            // Arrange
            coEvery { dao.getLoadState(BLOCKCHAIN, ADDRESS) } returns
                BlockBookLoadStateEntity(BLOCKCHAIN, ADDRESS, nextPage = 4, isCompleted = false)

            // Act
            val actual = repository.getLoadState(network, ADDRESS)

            // Assert
            assertThat(actual).isEqualTo(BlockBookLoadState.InProgress(4))
        }
    }

    @Test
    fun `GIVEN stored data WHEN clearAll THEN every table is cleared`() {
        // Arrange
        every { database.clearAllTables() } just Runs

        // Act
        repository.clearAll()

        // Assert
        verify(exactly = 1) { database.clearAllTables() }
    }

    @Nested
    inner class GetTransactionsPage {

        @Test
        fun `GIVEN more blocks than the limit WHEN getTransactionsPage THEN the window ends at the limit and the next starts`() =
            runTest {
                // Arrange
                coEvery { dao.getBlockHeights(BLOCKCHAIN, ADDRESS, Long.MAX_VALUE, 3) } returns listOf(500L, 400L, 300L)
                stubRead(fromBlock = 400L, toBlock = Long.MAX_VALUE, txids = listOf("0xa", "0xb"))

                // Act
                val actual = repository.getTransactionsPage(query, cursor = null, limit = 2)

                // Assert
                assertThat(actual.transactions.map { it.txid }).containsExactly("0xa", "0xb")
                assertThat(actual.nextCursor).isEqualTo(BlockBookHistoryCursor(toBlockHeight = 300L))
            }

        @Test
        fun `GIVEN a cursor WHEN getTransactionsPage THEN the window starts at the cursor block`() = runTest {
            // Arrange
            coEvery { dao.getBlockHeights(BLOCKCHAIN, ADDRESS, 300L, 3) } returns listOf(300L, 200L)
            stubRead(fromBlock = 200L, toBlock = 300L, txids = listOf("0xc"))

            // Act
            val actual = repository.getTransactionsPage(query, BlockBookHistoryCursor(300L), limit = 2)

            // Assert
            assertThat(actual).isEqualTo(
                BlockBookTransactionsPage(transactions = actual.transactions, nextCursor = null),
            )
            assertThat(actual.transactions.map { it.txid }).containsExactly("0xc")
        }

        @Test
        fun `GIVEN nothing stored WHEN getTransactionsPage THEN the page is empty and the last`() = runTest {
            // Arrange
            coEvery { dao.getBlockHeights(BLOCKCHAIN, ADDRESS, Long.MAX_VALUE, 11) } returns emptyList()

            // Act
            val actual = repository.getTransactionsPage(query, cursor = null, limit = 10)

            // Assert
            assertThat(actual).isEqualTo(BlockBookTransactionsPage(transactions = emptyList(), nextCursor = null))
        }

        @Test
        fun `GIVEN a limit below one WHEN getTransactionsPage THEN it is refused`() = runTest {
            // Act
            val actual = runCatching { repository.getTransactionsPage(query, cursor = null, limit = 0) }

            // Assert
            assertThat(actual.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun `GIVEN stored data WHEN getTransactions THEN the whole history is read`() = runTest {
        // Arrange
        stubRead(fromBlock = 0L, toBlock = Long.MAX_VALUE, txids = listOf("0xa"))

        // Act
        val actual = repository.getTransactions(query)

        // Assert
        assertThat(actual.map { it.txid }).containsExactly("0xa")
    }

    @Nested
    inner class TokensOfTheUser {

        private val usdc = factory.createToken(Blockchain.Ethereum, contractAddress = BlockBookFixtures.CONTRACT)
        private val tokenQuery = query.copy(tokens = setOf(usdc))

        @Test
        fun `GIVEN a transaction whose only record of the address is a token the user did not add WHEN getTransactions THEN it is left out`() =
            runTest {
                // Arrange
                stubRows(
                    transactionOf("0xspam", from = OTHER, token = FAKE_CONTRACT),
                    transactionOf("0xusdc", from = OTHER, token = BlockBookFixtures.CONTRACT),
                )

                // Act
                val actual = repository.getTransactions(tokenQuery)

                // Assert
                assertThat(actual.map { it.txid }).containsExactly("0xusdc")
            }

        @Test
        fun `GIVEN a transaction the address signed with a token the user did not add WHEN getTransactions THEN it stays`() =
            runTest {
                // Arrange
                stubRows(transactionOf("0xsigned", from = ADDRESS, token = FAKE_CONTRACT, isSigned = true))

                // Act
                val actual = repository.getTransactions(tokenQuery)

                // Assert
                assertThat(actual.map { it.txid }).containsExactly("0xsigned")
            }

        @Test
        fun `GIVEN a coin sent to the address with a token the user did not add WHEN getTransactions THEN it stays`() =
            runTest {
                // Arrange
                stubRows(transactionOf("0xcoin", from = OTHER, token = FAKE_CONTRACT, isCoinToUs = true))

                // Act
                val actual = repository.getTransactions(tokenQuery)

                // Assert
                assertThat(actual.map { it.txid }).containsExactly("0xcoin")
            }

        @Test
        fun `GIVEN a token of the user in different case WHEN getTransactions THEN it stays`() = runTest {
            // Arrange
            stubRows(transactionOf("0xusdc", from = OTHER, token = BlockBookFixtures.CONTRACT.lowercase()))

            // Act
            val actual = repository.getTransactions(tokenQuery)

            // Assert
            assertThat(actual.map { it.txid }).containsExactly("0xusdc")
        }

        @Test
        fun `GIVEN a token the user removed but the address sent WHEN getTransactions THEN what came of it stays`() =
            runTest {
                // Arrange
                stubRows(
                    transactionOf("0xreceived", from = OTHER, token = SENT_CONTRACT),
                    transactionOf("0xspam", from = OTHER, token = FAKE_CONTRACT),
                )

                // Act
                val actual = repository.getTransactions(query.copy(sentContracts = setOf(SENT_CONTRACT.lowercase())))

                // Assert
                assertThat(actual.map { it.txid }).containsExactly("0xreceived")
            }

        @Test
        fun `GIVEN a made-up token next to a zero transfer of a token of the user WHEN getTransactions THEN it is left out`() =
            runTest {
                // Arrange
                val zeroUsdc = BlockBookFixtures.tokenTransfer(from = ADDRESS, to = OTHER, value = "0")
                stubRows(
                    transactionOf("0xspam", from = OTHER, token = FAKE_CONTRACT, otherTransfers = listOf(zeroUsdc)),
                )

                // Act
                val actual = repository.getTransactions(tokenQuery)

                // Assert
                assertThat(actual).isEmpty()
            }

        private fun transactionOf(
            txid: String,
            from: String,
            token: String,
            isSigned: Boolean = false,
            isCoinToUs: Boolean = false,
            otherTransfers: List<GetAddressResponse.Transaction.TokenTransfer> = emptyList(),
        ): BlockBookTxRows = BlockBookFixtures.transaction(
            txid = txid,
            vin = listOf(BlockBookFixtures.vin(from, isOwn = isSigned.takeIf { it })),
            vout = listOf(
                if (isCoinToUs) {
                    BlockBookFixtures.vout(ADDRESS, value = "5", isOwn = true)
                } else {
                    BlockBookFixtures.vout(OTHER, value = "0")
                },
            ),
            tokenTransfers = listOf(BlockBookFixtures.tokenTransfer(from = from, to = ADDRESS, contract = token)) +
                otherTransfers,
        ).toRows(BLOCKCHAIN, ADDRESS)!!

        private fun stubRows(vararg rows: BlockBookTxRows) {
            coEvery { dao.getTransactions(BLOCKCHAIN, ADDRESS, 0L, Long.MAX_VALUE) } returns rows.map { it.tx }
            coEvery { dao.getInputs(BLOCKCHAIN, ADDRESS, 0L, Long.MAX_VALUE) } returns rows.flatMap { it.inputs }
            coEvery { dao.getOutputs(BLOCKCHAIN, ADDRESS, 0L, Long.MAX_VALUE) } returns rows.flatMap { it.outputs }
            coEvery { dao.getTokenTransfers(BLOCKCHAIN, ADDRESS, 0L, Long.MAX_VALUE) } returns
                rows.flatMap { it.tokenTransfers }
            coEvery { dao.getInternalTransfers(BLOCKCHAIN, ADDRESS, 0L, Long.MAX_VALUE) } returns emptyList()
            coEvery { dao.getTronVotes(BLOCKCHAIN, ADDRESS, 0L, Long.MAX_VALUE) } returns emptyList()
        }
    }

    @Nested
    inner class GetSentContracts {

        @Test
        fun `GIVEN stored transfers of the address WHEN getSentContracts THEN the contracts of those it made`() =
            runTest {
                // Arrange
                coEvery { dao.getSentTokenTransfers(BLOCKCHAIN, ADDRESS) } returns listOf(
                    sentTransfer("0xsigned", contract = SENT_CONTRACT, isSigned = true),
                    sentTransfer(
                        hash = "0xgasless",
                        contract = BlockBookFixtures.CONTRACT,
                        methodId = "0x4b072692",
                        to = OTHER,
                    ),
                    sentTransfer("0xspoof", contract = FAKE_CONTRACT),
                )

                // Act
                val actual = repository.getSentContracts(
                    network = factory.ethereum.network,
                    address = ADDRESS,
                    gaslessFees = GaslessFees(
                        collectors = setOf(OTHER.lowercase()),
                        userTokens = setOf(BlockBookFixtures.CONTRACT.lowercase()),
                        loadServiceTokens = { emptySet() },
                    ),
                )

                // Assert
                assertThat(actual).containsExactly(SENT_CONTRACT.lowercase(), BlockBookFixtures.CONTRACT.lowercase())
            }

        private fun sentTransfer(
            hash: String,
            contract: String,
            isSigned: Boolean = false,
            methodId: String? = "0xa9059cbb",
            to: String = BlockBookFixtures.EXTRA,
        ) = SentTokenTransfer(
            hash = hash,
            contractAddress = contract,
            toAddress = to,
            methodId = methodId,
            isSigned = isSigned,
        )
    }

    private fun stubRead(fromBlock: Long, toBlock: Long, txids: List<String>) {
        coEvery { dao.getTransactions(BLOCKCHAIN, ADDRESS, fromBlock, toBlock) } returns txids.map(::txEntity)
        coEvery { dao.getInputs(BLOCKCHAIN, ADDRESS, fromBlock, toBlock) } returns emptyList()
        coEvery { dao.getOutputs(BLOCKCHAIN, ADDRESS, fromBlock, toBlock) } returns emptyList()
        coEvery { dao.getTokenTransfers(BLOCKCHAIN, ADDRESS, fromBlock, toBlock) } returns emptyList()
        coEvery { dao.getInternalTransfers(BLOCKCHAIN, ADDRESS, fromBlock, toBlock) } returns emptyList()
        coEvery { dao.getTronVotes(BLOCKCHAIN, ADDRESS, fromBlock, toBlock) } returns emptyList()
    }

    private fun txEntity(txid: String): BlockBookTxEntity =
        BlockBookFixtures.transaction(txid = txid, blockHeight = 100).toRows(BLOCKCHAIN, ADDRESS)!!.tx

    private companion object {
        val BLOCKCHAIN = Blockchain.Ethereum.id
        const val TIME_SECONDS = 1_700_000_000L
        const val SENT_CONTRACT = "0x6982508145454Ce325dDbE47a25d4ec3d2311933"
        const val FAKE_CONTRACT = "0x31c17aC30eca01eCf61CbFdfFc7e65b8069f5a48"
    }
}