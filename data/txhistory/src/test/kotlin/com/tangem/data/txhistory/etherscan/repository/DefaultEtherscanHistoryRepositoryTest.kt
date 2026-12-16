package com.tangem.data.txhistory.etherscan.repository

import androidx.room.withTransaction
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.etherscan.EtherscanAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.etherscan.EtherscanPage
import com.tangem.blockchain.transactionhistory.blockchains.polygon.network.EtherscanInternalTransaction
import com.tangem.blockchain.transactionhistory.blockchains.polygon.network.PolygonTransaction
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.txhistory.type.GaslessFees
import com.tangem.domain.txhistory.models.EtherscanHistoryCursor
import com.tangem.domain.txhistory.models.EtherscanHistoryQuery
import com.tangem.domain.txhistory.models.EtherscanLoadState
import com.tangem.domain.txhistory.models.EtherscanLoadStates
import com.tangem.domain.txhistory.models.EtherscanTransactionsPage
import com.tangem.store.datasource.txhistory.SentTokenTransfer
import com.tangem.store.datasource.txhistory.etherscan.db.EtherscanHistoryDatabase
import com.tangem.store.datasource.txhistory.etherscan.db.dao.EtherscanHistoryDao
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanLoadStateEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanStream
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity
import com.tangem.test.core.ProvideTestModels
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
import org.junit.jupiter.params.ParameterizedTest

internal class DefaultEtherscanHistoryRepositoryTest {

    private val database: EtherscanHistoryDatabase = mockk()
    private val dao: EtherscanHistoryDao = mockk()
    private val provider: EtherscanAddressHistoryProvider = mockk()

    private val repository = DefaultEtherscanHistoryRepository(database = database, dao = dao)

    private val factory = MockCryptoCurrencyFactory()
    private val network = factory.ethereum.network
    private val query = EtherscanHistoryQuery(
        coin = factory.ethereum,
        address = ADDRESS,
        tokens = setOf(factory.createToken(Blockchain.Ethereum, contractAddress = USDC)),
        sentContracts = emptySet(),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(database, dao, provider)
        mockkStatic("androidx.room.RoomDatabaseKt")
        val block = slot<suspend () -> Any?>()
        coEvery { database.withTransaction(capture(block)) } coAnswers { block.captured.invoke() }
        coEvery { dao.upsertLoadState(any()) } just Runs
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadNormalTransactionsPage {

        @Test
        fun `GIVEN a page WHEN load THEN its records are upserted and the stored page is returned`() = runTest {
            // Arrange
            val stored = slot<List<EtherscanNormalTxEntity>>()
            coEvery { provider.getNormalTransactionsPage(ADDRESS, 500L) } returns Result.Success(
                EtherscanPage(
                    transactions = listOf(polygonTransaction(HASH_1, block = 400), polygonTransaction(HASH_2, 300)),
                    nextEndBlock = 250L,
                ),
            )
            coEvery { dao.upsertNormalTxs(capture(stored)) } just Runs

            // Act
            val actual = repository.loadNormalTransactionsPage(provider, network, ADDRESS, endBlock = 500L)

            // Assert
            assertThat(actual).isEqualTo(
                EtherscanLoadedPage(
                    transactions = listOf(
                        EtherscanLoadedTransaction(HASH_1, blockNumber = 400L, timestampSeconds = TIMESTAMP_SECONDS),
                        EtherscanLoadedTransaction(HASH_2, blockNumber = 300L, timestampSeconds = TIMESTAMP_SECONDS),
                    ),
                    nextEndBlock = 250L,
                ),
            )
            assertThat(stored.captured.map { Triple(it.chainId, it.address, it.hash) }).containsExactly(
                Triple(CHAIN_ID, ADDRESS, HASH_1),
                Triple(CHAIN_ID, ADDRESS, HASH_2),
            ).inOrder()
        }

        @Test
        fun `GIVEN a page with more behind WHEN load THEN the state goes on from next end block with the page`() =
            runTest {
                // Arrange
                coEvery { provider.getNormalTransactionsPage(ADDRESS, 500L) } returns Result.Success(
                    EtherscanPage(transactions = listOf(polygonTransaction(HASH_1, block = 400)), nextEndBlock = 250L),
                )
                coEvery { dao.upsertNormalTxs(any()) } just Runs

                // Act
                repository.loadNormalTransactionsPage(provider, network, ADDRESS, endBlock = 500L)

                // Assert
                coVerifyOrder {
                    database.withTransaction(any<suspend () -> Any?>())
                    dao.upsertNormalTxs(any())
                    dao.upsertLoadState(
                        EtherscanLoadStateEntity(
                            chainId = CHAIN_ID,
                            address = ADDRESS,
                            stream = EtherscanStream.Normal,
                            nextEndBlock = 250L,
                            isCompleted = false,
                        ),
                    )
                }
            }

        @Test
        fun `GIVEN the list is exhausted WHEN load THEN the state is completed`() = runTest {
            // Arrange
            coEvery { provider.getNormalTransactionsPage(ADDRESS, 250L) } returns Result.Success(
                EtherscanPage(transactions = emptyList(), nextEndBlock = null),
            )
            coEvery { dao.upsertNormalTxs(any()) } just Runs

            // Act
            repository.loadNormalTransactionsPage(provider, network, ADDRESS, endBlock = 250L)

            // Assert
            coVerify(exactly = 1) {
                dao.upsertLoadState(
                    EtherscanLoadStateEntity(
                        chainId = CHAIN_ID,
                        address = ADDRESS,
                        stream = EtherscanStream.Normal,
                        nextEndBlock = null,
                        isCompleted = true,
                    ),
                )
            }
        }

        @Test
        fun `GIVEN the list is exhausted WHEN load THEN an empty page without a next block is returned`() = runTest {
            // Arrange
            coEvery { provider.getNormalTransactionsPage(ADDRESS, null) } returns Result.Success(
                EtherscanPage(transactions = emptyList(), nextEndBlock = null),
            )
            coEvery { dao.upsertNormalTxs(any()) } just Runs

            // Act
            val actual = repository.loadNormalTransactionsPage(provider, network, ADDRESS, endBlock = null)

            // Assert
            assertThat(actual).isEqualTo(EtherscanLoadedPage(transactions = emptyList(), nextEndBlock = null))
        }

        @Test
        fun `GIVEN the provider fails WHEN load THEN the failure is thrown and nothing is stored`() = runTest {
            // Arrange
            val failure = BlockchainSdkError.CustomError("Max rate limit reached")
            coEvery { provider.getNormalTransactionsPage(ADDRESS, null) } returns Result.Failure(failure)

            // Act
            val actual = runCatching { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) }

            // Assert
            assertThat(actual.exceptionOrNull()).isSameInstanceAs(failure)
            coVerify(exactly = 0) { dao.upsertNormalTxs(any()) }
            coVerify(exactly = 0) { dao.upsertLoadState(any()) }
        }

        @Test
        fun `GIVEN a network without chain id WHEN load THEN rejected and the provider is not asked`() = runTest {
            // Act
            val actual = runCatching {
                repository.loadNormalTransactionsPage(provider, factory.bitcoin.network, ADDRESS, endBlock = null)
            }

            // Assert
            assertThat(actual.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
            coVerify(exactly = 0) { provider.getNormalTransactionsPage(any(), any()) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadTokenTransfersPage {

        @Test
        fun `GIVEN identical transfers in a transaction WHEN load THEN they are upserted under their own positions`() =
            runTest {
                // Arrange
                val stored = slot<List<EtherscanTokenTxEntity>>()
                coEvery { provider.getTokenTransfersPage(ADDRESS, null) } returns Result.Success(
                    EtherscanPage(
                        transactions = listOf(
                            polygonTransaction(HASH_1, block = 400),
                            polygonTransaction(HASH_1, block = 400),
                        ),
                        nextEndBlock = null,
                    ),
                )
                coEvery { dao.upsertTokenTxs(capture(stored)) } just Runs

                // Act
                val actual = repository.loadTokenTransfersPage(provider, network, ADDRESS, endBlock = null)

                // Assert
                assertThat(actual).isEqualTo(
                    EtherscanLoadedPage(
                        transactions = List(2) {
                            EtherscanLoadedTransaction(HASH_1, blockNumber = 400L, timestampSeconds = TIMESTAMP_SECONDS)
                        },
                        nextEndBlock = null,
                    ),
                )
                assertThat(stored.captured.map { Triple(it.chainId, it.hash, it.position) }).containsExactly(
                    Triple(CHAIN_ID, HASH_1, 0),
                    Triple(CHAIN_ID, HASH_1, 1),
                ).inOrder()
            }

        @Test
        fun `GIVEN a page WHEN load THEN the state of the token list is saved`() = runTest {
            // Arrange
            coEvery { provider.getTokenTransfersPage(ADDRESS, null) } returns Result.Success(
                EtherscanPage(transactions = emptyList(), nextEndBlock = 120L),
            )
            coEvery { dao.upsertTokenTxs(any()) } just Runs

            // Act
            repository.loadTokenTransfersPage(provider, network, ADDRESS, endBlock = null)

            // Assert
            coVerify(exactly = 1) {
                dao.upsertLoadState(
                    EtherscanLoadStateEntity(CHAIN_ID, ADDRESS, EtherscanStream.Token, nextEndBlock = 120L, false),
                )
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LoadInternalTransactionsPage {

        @Test
        fun `GIVEN a page WHEN load THEN its records are upserted and the stored page is returned`() = runTest {
            // Arrange
            val stored = slot<List<EtherscanInternalTxEntity>>()
            coEvery { provider.getInternalTransactionsPage(ADDRESS, 900L) } returns Result.Success(
                EtherscanPage(transactions = listOf(internalTransaction(HASH_1, block = 400)), nextEndBlock = 300L),
            )
            coEvery { dao.upsertInternalTxs(capture(stored)) } just Runs

            // Act
            val actual = repository.loadInternalTransactionsPage(provider, network, ADDRESS, endBlock = 900L)

            // Assert
            assertThat(actual).isEqualTo(
                EtherscanLoadedPage(
                    transactions = listOf(
                        EtherscanLoadedTransaction(HASH_1, blockNumber = 400L, timestampSeconds = TIMESTAMP_SECONDS),
                    ),
                    nextEndBlock = 300L,
                ),
            )
            assertThat(stored.captured.map { Triple(it.chainId, it.address, it.hash) })
                .containsExactly(Triple(CHAIN_ID, ADDRESS, HASH_1))
        }

        @Test
        fun `GIVEN a page WHEN load THEN the state of the internal list is saved`() = runTest {
            // Arrange
            coEvery { provider.getInternalTransactionsPage(ADDRESS, null) } returns Result.Success(
                EtherscanPage(transactions = emptyList(), nextEndBlock = null),
            )
            coEvery { dao.upsertInternalTxs(any()) } just Runs

            // Act
            repository.loadInternalTransactionsPage(provider, network, ADDRESS, endBlock = null)

            // Assert
            coVerify(exactly = 1) {
                dao.upsertLoadState(
                    EtherscanLoadStateEntity(CHAIN_ID, ADDRESS, EtherscanStream.Internal, nextEndBlock = null, true),
                )
            }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetLoadStates {

        @Test
        fun `GIVEN rows of some lists WHEN getLoadStates THEN each list has its state and the rest is not started`() =
            runTest {
                // Arrange
                coEvery { dao.getLoadStates(CHAIN_ID, ADDRESS) } returns listOf(
                    EtherscanLoadStateEntity(CHAIN_ID, ADDRESS, EtherscanStream.Normal, nextEndBlock = 250L, false),
                    EtherscanLoadStateEntity(CHAIN_ID, ADDRESS, EtherscanStream.Internal, nextEndBlock = null, true),
                )

                // Act
                val actual = repository.getLoadStates(network, ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    EtherscanLoadStates(
                        normal = EtherscanLoadState.InProgress(nextEndBlock = 250L),
                        token = EtherscanLoadState.NotStarted,
                        internal = EtherscanLoadState.Completed,
                    ),
                )
            }

        @Test
        fun `GIVEN a network without chain id WHEN getLoadStates THEN nothing is started and nothing is read`() =
            runTest {
                // Act
                val actual = repository.getLoadStates(factory.bitcoin.network, ADDRESS)

                // Assert
                assertThat(actual).isEqualTo(
                    EtherscanLoadStates(
                        normal = EtherscanLoadState.NotStarted,
                        token = EtherscanLoadState.NotStarted,
                        internal = EtherscanLoadState.NotStarted,
                    ),
                )
                coVerify(exactly = 0) { dao.getLoadStates(any(), any()) }
            }

        @Test
        fun `GIVEN dao fails WHEN getLoadStates THEN the failure is thrown`() = runTest {
            // Arrange
            val cause = IllegalStateException("disk")
            coEvery { dao.getLoadStates(any(), any()) } throws cause

            // Act
            val actual = runCatching { repository.getLoadStates(network, ADDRESS) }

            // Assert
            assertThat(actual.exceptionOrNull()).isSameInstanceAs(cause)
        }
    }

    @Nested
    inner class GetSentContracts {

        @Test
        fun `GIVEN stored transfers of the address WHEN getSentContracts THEN the contracts of those it made`() =
            runTest {
                // Arrange
                coEvery { dao.getSentTokenTransfers(CHAIN_ID, ADDRESS) } returns listOf(
                    sentTransfer(HASH_1, contract = PEPE, isSigned = true),
                    sentTransfer(HASH_2, contract = USDC, isSigned = false),
                )

                // Act
                val actual = repository.getSentContracts(network, ADDRESS, gaslessFees())

                // Assert
                assertThat(actual).containsExactly(PEPE)
            }

        @Test
        fun `GIVEN a gasless fee and a spoofed one WHEN getSentContracts THEN only the real token counts`() =
            runTest {
                // Arrange
                coEvery { dao.getSentTokenTransfers(CHAIN_ID, ADDRESS) } returns listOf(
                    sentTransfer(HASH_1, contract = USDC, isSigned = false, methodId = "0x4b072692", to = OTHER),
                    sentTransfer(HASH_2, contract = PEPE, isSigned = false, methodId = "0x4b072692", to = OTHER),
                )

                // Act
                val actual = repository.getSentContracts(
                    network = network,
                    address = ADDRESS,
                    gaslessFees = gaslessFees(collectors = setOf(OTHER), userTokens = setOf(USDC)),
                )

                // Assert
                assertThat(actual).containsExactly(USDC)
            }

        @Test
        fun `GIVEN a network without chain id WHEN getSentContracts THEN empty and nothing is read`() = runTest {
            // Act
            val actual = repository.getSentContracts(factory.bitcoin.network, ADDRESS, gaslessFees())

            // Assert
            assertThat(actual).isEmpty()
            coVerify(exactly = 0) { dao.getSentTokenTransfers(any(), any()) }
        }

        private fun gaslessFees(collectors: Set<String> = emptySet(), userTokens: Set<String> = emptySet()) =
            GaslessFees(
                collectors = collectors,
                userTokens = userTokens,
                loadServiceTokens = { emptySet() },
            )

        private fun sentTransfer(
            hash: String,
            contract: String,
            isSigned: Boolean,
            methodId: String? = "0xa9059cbb",
            to: String = OTHER,
        ) = SentTokenTransfer(
            hash = hash,
            contractAddress = contract,
            toAddress = to,
            methodId = methodId,
            isSigned = isSigned,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetTransactions {

        @Test
        fun `GIVEN stored rows WHEN getTransactions THEN whole range is read in one transaction and converted`() =
            runTest {
                // Arrange
                coEvery { dao.getNormalTxs(CHAIN_ID, ADDRESS, 0L, Long.MAX_VALUE) } returns
                    listOf(normalRow(HASH_1, blockNumber = 100))
                coEvery { dao.getTokenTxs(CHAIN_ID, ADDRESS, setOf(USDC), 0L, Long.MAX_VALUE) } returns
                    listOf(tokenRow(HASH_2, blockNumber = 90))
                coEvery { dao.getInternalTxs(CHAIN_ID, ADDRESS, 0L, Long.MAX_VALUE) } returns emptyList()

                // Act
                val actual = repository.getTransactions(query)

                // Assert
                assertThat(actual.map { it.hash }).containsExactly(HASH_1, HASH_2).inOrder()
                coVerify(exactly = 1) { database.withTransaction(any<suspend () -> Any?>()) }
            }

        @Test
        fun `GIVEN no tokens added WHEN getTransactions THEN no token contract is asked for`() = runTest {
            // Arrange
            val noTokens = query.copy(tokens = emptySet())
            coEvery { dao.getNormalTxs(any(), any(), any(), any()) } returns emptyList()
            coEvery { dao.getTokenTxs(any(), any(), any(), any(), any()) } returns emptyList()
            coEvery { dao.getInternalTxs(any(), any(), any(), any()) } returns emptyList()

            // Act
            val actual = repository.getTransactions(noTokens)

            // Assert
            assertThat(actual).isEmpty()
            coVerify(exactly = 1) { dao.getTokenTxs(CHAIN_ID, ADDRESS, emptySet(), 0L, Long.MAX_VALUE) }
        }

        @Test
        fun `GIVEN tokens the address sent WHEN getTransactions THEN they are asked for with the tokens of the user once each`() =
            runTest {
                // Arrange
                val withSent = query.copy(sentContracts = setOf(USDC.uppercase(), PEPE))
                coEvery { dao.getNormalTxs(any(), any(), any(), any()) } returns emptyList()
                coEvery { dao.getTokenTxs(any(), any(), any(), any(), any()) } returns emptyList()
                coEvery { dao.getInternalTxs(any(), any(), any(), any()) } returns emptyList()

                // Act
                repository.getTransactions(withSent)

                // Assert
                coVerify(exactly = 1) { dao.getTokenTxs(CHAIN_ID, ADDRESS, setOf(USDC, PEPE), 0L, Long.MAX_VALUE) }
            }

        @Test
        fun `GIVEN a network without chain id WHEN getTransactions THEN empty and nothing is read`() = runTest {
            // Arrange
            val bitcoin = query.copy(coin = factory.bitcoin, tokens = emptySet())

            // Act
            val actual = repository.getTransactions(bitcoin)

            // Assert
            assertThat(actual).isEmpty()
            coVerify(exactly = 0) { database.withTransaction(any<suspend () -> Any?>()) }
        }

        @Test
        fun `GIVEN dao fails WHEN getTransactions THEN the failure is thrown`() = runTest {
            // Arrange
            val cause = IllegalStateException("disk")
            coEvery { dao.getNormalTxs(any(), any(), any(), any()) } throws cause

            // Act
            val actual = runCatching { repository.getTransactions(query) }

            // Assert
            assertThat(actual.exceptionOrNull()).isSameInstanceAs(cause)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetTransactionsPage {

        @Test
        fun `GIVEN more blocks than the limit WHEN page THEN window ends at the limit-th block, cursor is the next`() =
            runTest {
                // Arrange
                stubBlocks(toBlock = Long.MAX_VALUE, limit = 3, blocks = listOf(100L, 90L, 80L))
                stubRows(fromBlock = 90L, toBlock = Long.MAX_VALUE)

                // Act
                val actual = repository.getTransactionsPage(query, cursor = null, limit = 2)

                // Assert
                assertThat(actual.transactions.map { it.hash }).containsExactly(HASH_1, HASH_2).inOrder()
                assertThat(actual.nextCursor).isEqualTo(EtherscanHistoryCursor(toBlock = 80L))
                coVerify(exactly = 1) { database.withTransaction(any<suspend () -> Any?>()) }
            }

        @Test
        fun `GIVEN exactly the limit of blocks left WHEN page THEN it is the last one`() = runTest {
            // Arrange
            stubBlocks(toBlock = Long.MAX_VALUE, limit = 3, blocks = listOf(100L, 90L))
            stubRows(fromBlock = 90L, toBlock = Long.MAX_VALUE)

            // Act
            val actual = repository.getTransactionsPage(query, cursor = null, limit = 2)

            // Assert
            assertThat(actual.nextCursor).isNull()
            assertThat(actual.transactions.map { it.hash }).containsExactly(HASH_1, HASH_2).inOrder()
        }

        @Test
        fun `GIVEN a cursor WHEN page THEN blocks above it are not read`() = runTest {
            // Arrange
            stubBlocks(toBlock = 80L, limit = 3, blocks = listOf(80L, 70L))
            stubRows(fromBlock = 70L, toBlock = 80L)

            // Act
            repository.getTransactionsPage(query, cursor = EtherscanHistoryCursor(80L), limit = 2)

            // Assert
            coVerify(exactly = 1) { dao.getNormalTxs(CHAIN_ID, ADDRESS, 70L, 80L) }
            coVerify(exactly = 1) { dao.getTokenTxs(CHAIN_ID, ADDRESS, setOf(USDC), 70L, 80L) }
            coVerify(exactly = 1) { dao.getInternalTxs(CHAIN_ID, ADDRESS, 70L, 80L) }
        }

        @Test
        fun `GIVEN no blocks WHEN page THEN empty last page and no rows are read`() = runTest {
            // Arrange
            stubBlocks(toBlock = Long.MAX_VALUE, limit = 3, blocks = emptyList())

            // Act
            val actual = repository.getTransactionsPage(query, cursor = null, limit = 2)

            // Assert
            assertThat(actual).isEqualTo(EMPTY_LAST_PAGE)
            coVerify(exactly = 0) { dao.getNormalTxs(any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN a network without chain id WHEN page THEN empty last page`() = runTest {
            // Arrange
            val bitcoin = query.copy(coin = factory.bitcoin, tokens = emptySet())

            // Act
            val actual = repository.getTransactionsPage(bitcoin, cursor = null, limit = 2)

            // Assert
            assertThat(actual).isEqualTo(EMPTY_LAST_PAGE)
        }

        @Test
        fun `GIVEN dao fails WHEN page THEN the failure is thrown`() = runTest {
            // Arrange
            val cause = IllegalStateException("disk")
            coEvery { dao.getBlockNumbers(any(), any(), any(), any(), any()) } throws cause

            // Act
            val actual = runCatching { repository.getTransactionsPage(query, cursor = null, limit = 2) }

            // Assert
            assertThat(actual.exceptionOrNull()).isSameInstanceAs(cause)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a limit that covers no block WHEN page THEN rejected`(limit: Int) = runTest {
            // Act
            val actual = runCatching { repository.getTransactionsPage(query, cursor = null, limit = limit) }

            // Assert
            assertThat(actual.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
        }

        @Suppress("unused")
        private fun provideTestModels() = listOf(0, -1, Int.MAX_VALUE)

        private fun stubBlocks(toBlock: Long, limit: Int, blocks: List<Long>) {
            coEvery { dao.getBlockNumbers(CHAIN_ID, ADDRESS, setOf(USDC), toBlock, limit) } returns blocks
        }

        private fun stubRows(fromBlock: Long, toBlock: Long) {
            coEvery { dao.getNormalTxs(CHAIN_ID, ADDRESS, fromBlock, toBlock) } returns
                listOf(normalRow(HASH_1, blockNumber = 100))
            coEvery { dao.getTokenTxs(CHAIN_ID, ADDRESS, setOf(USDC), fromBlock, toBlock) } returns
                listOf(tokenRow(HASH_2, blockNumber = 90))
            coEvery { dao.getInternalTxs(CHAIN_ID, ADDRESS, fromBlock, toBlock) } returns emptyList()
        }
    }

    @Test
    fun `GIVEN stored history WHEN clearAll THEN every table of the database is cleared`() {
        // Arrange
        every { database.clearAllTables() } just Runs

        // Act
        repository.clearAll()

        // Assert
        verify(exactly = 1) { database.clearAllTables() }
    }

    private fun polygonTransaction(hash: String, block: Long) = PolygonTransaction(
        confirmations = "12",
        contractAddress = USDC,
        from = OTHER,
        functionName = null,
        methodId = null,
        gasPrice = "1000000000",
        gasUsed = "21000",
        hash = hash,
        isError = "0",
        timeStamp = TIMESTAMP_SECONDS.toString(),
        to = ADDRESS,
        txReceiptStatus = "1",
        value = "5",
        input = "0x",
        blockNumber = block.toString(),
        transactionIndex = "1",
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimal = "6",
        statusRep = null,
        l1FeesPaid = null,
        fee = null,
    )

    private fun internalTransaction(hash: String, block: Long) = EtherscanInternalTransaction(
        blockNumber = block.toString(),
        timeStamp = TIMESTAMP_SECONDS.toString(),
        hash = hash,
        from = OTHER,
        to = ADDRESS,
        value = "1000",
        type = "call",
        isError = "0",
        transactionHash = null,
        traceId = "0",
        index = null,
        callType = null,
        transactionIndex = "1",
    )

    private fun normalRow(hash: String, blockNumber: Long) = EtherscanNormalTxEntity(
        chainId = CHAIN_ID,
        address = ADDRESS,
        blockNumber = blockNumber,
        transactionIndex = 1,
        timestampSeconds = TIMESTAMP_SECONDS,
        hash = hash,
        fromAddress = ADDRESS,
        toAddress = OTHER,
        value = "5",
        contractAddress = "",
        isError = "0",
        txReceiptStatus = "1",
        confirmations = "12",
        gasUsed = "21000",
        gasPrice = "1000000000",
        l1FeesPaid = null,
        fee = null,
        input = "0x",
        methodId = null,
        functionName = null,
    )

    private fun tokenRow(hash: String, blockNumber: Long) = EtherscanTokenTxEntity(
        chainId = CHAIN_ID,
        address = ADDRESS,
        blockNumber = blockNumber,
        transactionIndex = 1,
        timestampSeconds = TIMESTAMP_SECONDS,
        hash = hash,
        fromAddress = OTHER,
        toAddress = ADDRESS,
        contractAddress = USDC,
        value = "5000000",
        tokenName = "USD Coin",
        tokenSymbol = "USDC",
        tokenDecimal = "6",
        statusRep = "1",
        input = "deprecated",
        methodId = null,
        functionName = null,
        position = 0,
    )

    private companion object {
        const val CHAIN_ID = 1L
        const val TIMESTAMP_SECONDS = 1_790_025_057L
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val OTHER = "0x2c6e7c809ac1adf71c6dd0d67d488d2938eff69a"
        const val USDC = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val PEPE = "0x6982508145454ce325ddbe47a25d4ec3d2311933"
        const val HASH_1 = "0x0000000000000000000000000000000000000000000000000000000000000001"
        const val HASH_2 = "0x0000000000000000000000000000000000000000000000000000000000000002"
        val EMPTY_LAST_PAGE = EtherscanTransactionsPage(transactions = emptyList(), nextCursor = null)
    }
}