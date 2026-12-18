package com.tangem.data.txhistory.csv

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.transactionhistory.blockchains.blockbook.BlockBookAddressHistoryProvider
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.blockbook.BlockBookModelFixtures
import com.tangem.data.txhistory.blockbook.repository.BlockBookLoadedPage
import com.tangem.data.txhistory.blockbook.repository.BlockBookLoadedTransaction
import com.tangem.data.txhistory.blockbook.repository.DefaultBlockBookHistoryRepository
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.csv.blockpit.BlockpitPage
import com.tangem.data.txhistory.csv.blockpit.BlockpitRow
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.type.GaslessFees
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.data.txhistory.type.result
import com.tangem.data.txhistory.type.tokenAmount
import com.tangem.data.txhistory.type.transferType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.BlockBookHistoryCursor
import com.tangem.domain.txhistory.models.BlockBookHistoryQuery
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.BlockBookTransactionsPage
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.domain.txhistory.models.BlockBookLoadState
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import kotlin.random.Random

internal class BlockBookAddressLoaderTest {

    private val repository: DefaultBlockBookHistoryRepository = mockk()
    private val provider: BlockBookAddressHistoryProvider = mockk()
    private val blockpitCsvWriter: BlockpitCsvWriter = mockk()
    private val txTypeDetector: TxTypeDetector = mockk()
    private val txTypeDetectorFactory: TxTypeDetector.Factory = mockk()
    private val detectorScope: CoroutineScope = TestScope()

    private val coin = DumpFixtures.coin(Blockchain.Ethereum)
    private val network = coin.network
    private val usdt = DumpFixtures.token(network, contractAddress = USDT, symbol = "USDT", decimals = 6)
    private val gaslessFees = GaslessFees(
        collectors = emptySet(),
        userTokens = emptySet(),
        loadServiceTokens = { emptySet() },
    )
    private val loader = run {
        every { txTypeDetectorFactory.create(any()) } returns txTypeDetector
        createLoader(from = null)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, provider, blockpitCsvWriter, txTypeDetector, txTypeDetectorFactory)
        every { txTypeDetectorFactory.create(any()) } returns txTypeDetector
        coEvery { txTypeDetector.gaslessFees(any()) } returns gaslessFees
        coEvery { repository.getSentContracts(network, ADDRESS, gaslessFees) } returns SENT_CONTRACTS
    }

    @Test
    fun `GIVEN loader of an address WHEN created THEN it owns the detector of that address coin wallet and tokens`() {
        // Act
        val created = createLoader(from = null, tokens = listOf(usdt))

        // Assert
        assertThat(created.txTypeDetector).isSameInstanceAs(txTypeDetector)
        verify(exactly = 1) {
            txTypeDetectorFactory.create(
                TxTypeContext(
                    address = ADDRESS,
                    coin = coin,
                    userWalletId = USER_WALLET_ID,
                    scope = detectorScope,
                    tokens = listOf(usdt),
                ),
            )
        }
    }

    @Test
    fun `GIVEN no page loaded WHEN load THEN the pages are loaded from the first until the list is exhausted`() =
        runTest {
            // Arrange
            coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.NotStarted
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } returns page(nextPage = 2)
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, 2) } returns page(nextPage = 3)
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, 3) } returns page(nextPage = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, 2) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, 3) }
        }

    @Test
    fun `GIVEN a list in progress WHEN load THEN it goes on from its next page`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.InProgress(nextPage = 4)
        coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, 4) } returns page(nextPage = null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, 4) }
        coVerify(exactly = 0) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
    }

    @Test
    fun `GIVEN the list completed WHEN load THEN nothing is asked of BlockBook`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.Completed

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 0) { repository.loadTransactionsPage(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a page that fails twice WHEN load THEN it is asked again after growing pauses and the list is loaded`() =
        runTest {
            // Arrange
            coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.NotStarted
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } throws
                IllegalStateException("rate limit") andThenThrows
                IllegalStateException("rate limit") andThen
                page(nextPage = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 3) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
            assertThat(currentTime).isEqualTo(3L)
        }

    @Test
    fun `GIVEN a later page that fails once WHEN load THEN only that page is asked again`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.NotStarted
        coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } returns page(nextPage = 2)
        coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, 2) } throws
            IllegalStateException("timeout") andThen
            page(nextPage = null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
        coVerify(exactly = 2) { repository.loadTransactionsPage(provider, network, ADDRESS, 2) }
    }

    @Test
    fun `GIVEN a later page that fails on every try WHEN load THEN it gives up after max retries and keeps what was stored`() =
        runTest {
            // Arrange
            coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.NotStarted
            coEvery {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    page = null,
                )
            } returns page(nextPage = 2)
            coEvery {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    page = 2,
                )
            } throws IllegalStateException("timeout")

            // Act
            val actual = try {
                loader.load()
                null
            } catch (e: LoadGaveUpException) {
                e
            }

            // Assert
            assertThat(actual).isInstanceOf(LoadGaveUpException::class.java)
            coVerify(exactly = 1) {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    page = null,
                )
            }
            coVerify(exactly = MAX_RETRIES + 1) {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    page = 2,
                )
            }
            verify(exactly = 0) { repository.clearAll() }
        }

    @Test
    fun `GIVEN a page that keeps failing WHEN the caller is cancelled THEN the retrying stops`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.NotStarted
        coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } throws
            IllegalStateException("rate limit")
        val loading = launch { loader.load() }

        // Act
        advanceTimeBy(2L)
        loading.cancelAndJoin()

        // Assert
        coVerify(exactly = 2) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
        assertThat(loading.isCancelled).isTrue()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Period {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a page WHEN load THEN the next page is asked only when the page has not passed the period start`(
            model: PeriodModel,
        ) = runTest {
            // Arrange
            val periodLoader = createLoader(from = model.from)
            coEvery { repository.getLoadState(network, ADDRESS) } returns BlockBookLoadState.NotStarted
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } returns
                page(nextPage = 2, timestampsSeconds = model.pageTimestampsSeconds)
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, 2) } returns page(nextPage = null)

            // Act
            periodLoader.load()

            // Assert
            coVerify(exactly = if (model.isNextPageAsked) 1 else 0) {
                repository.loadTransactionsPage(provider, network, ADDRESS, 2)
            }
        }

        private fun provideTestModels() = listOf(
            PeriodModel(from = null, pageTimestampsSeconds = listOf(100L), isNextPageAsked = true),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = listOf(2_000L, 1_500L), isNextPageAsked = true),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = listOf(2_000L, 1_000L), isNextPageAsked = true),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = listOf(2_000L, 999L), isNextPageAsked = false),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = emptyList(), isNextPageAsked = true),
        )
    }

    data class PeriodModel(val from: Instant?, val pageTimestampsSeconds: List<Long>, val isNextPageAsked: Boolean)

    @Test
    fun `GIVEN a period WHEN writeBlockpitCsv THEN the writer gets the file, the period and the stored pages`() =
        runTest {
            // Arrange
            val file = File("report.csv")
            val readPage =
                slot<suspend (BlockBookHistoryCursor?) -> BlockpitPage<BlockBookTransaction, BlockBookHistoryCursor>>()
            val tx = BlockBookModelFixtures.transaction(txid = "0xa")
            val cursor = BlockBookHistoryCursor(toBlockHeight = 500L)
            val next = BlockBookHistoryCursor(toBlockHeight = 300L)
            coEvery {
                blockpitCsvWriter.appendRows<BlockBookTransaction, BlockBookHistoryCursor>(
                    file = file,
                    fromSeconds = 1_000L,
                    timestampMillisOf = any(),
                    toRows = any(),
                    readPage = capture(readPage),
                )
            } returns Unit
            coEvery { repository.getTransactionsPage(any(), cursor, any()) } returns
                BlockBookTransactionsPage(transactions = listOf(tx), nextCursor = next)

            // Act
            createLoader(from = at(1_000L)).writeBlockpitCsv(file, WALLET_NAME)
            val actual = readPage.captured(cursor)

            // Assert
            assertThat(actual).isEqualTo(BlockpitPage(transactions = listOf(tx), nextCursor = next))
            coVerify(exactly = 1) {
                repository.getTransactionsPage(
                    query = BlockBookHistoryQuery(
                        coin = coin,
                        address = ADDRESS,
                        tokens = emptySet(),
                        sentContracts = SENT_CONTRACTS,
                    ),
                    cursor = cursor,
                    limit = any(),
                )
            }
        }

    @Test
    fun `GIVEN tokens in the dump WHEN writeBlockpitCsv THEN the stored pages are read for those tokens`() = runTest {
        // Arrange
        val usdc = DumpFixtures.token(coin.network, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", "USDC", 6)
        val readPage =
            slot<suspend (BlockBookHistoryCursor?) -> BlockpitPage<BlockBookTransaction, BlockBookHistoryCursor>>()
        coEvery {
            blockpitCsvWriter.appendRows<BlockBookTransaction, BlockBookHistoryCursor>(
                file = any(),
                fromSeconds = any(),
                timestampMillisOf = any(),
                toRows = any(),
                readPage = capture(readPage),
            )
        } returns Unit
        coEvery { repository.getTransactionsPage(any(), null, any()) } returns
            BlockBookTransactionsPage(transactions = emptyList(), nextCursor = null)

        // Act
        createLoader(from = null, tokens = listOf(usdc)).writeBlockpitCsv(File("report.csv"), WALLET_NAME)
        readPage.captured(null)

        // Assert
        coVerify(exactly = 1) {
            repository.getTransactionsPage(
                query = BlockBookHistoryQuery(
                    coin = coin,
                    address = ADDRESS,
                    tokens = setOf(usdc),
                    sentContracts = SENT_CONTRACTS,
                ),
                cursor = null,
                limit = any(),
            )
        }
        coVerify(exactly = 1) { txTypeDetector.gaslessFees(userTokens = listOf(usdc)) }
    }

    @Test
    fun `GIVEN no period WHEN writeBlockpitCsv THEN the writer gets no period start`() = runTest {
        // Arrange
        val file = File("report.csv")
        coEvery {
            blockpitCsvWriter.appendRows<BlockBookTransaction, BlockBookHistoryCursor>(file, null, any(), any(), any())
        } returns Unit

        // Act
        loader.writeBlockpitCsv(file, WALLET_NAME)

        // Assert
        coVerify(exactly = 1) {
            blockpitCsvWriter.appendRows<BlockBookTransaction, BlockBookHistoryCursor>(file, null, any(), any(), any())
        }
    }

    @Test
    fun `GIVEN a transaction WHEN its row is made THEN the detector types it and the comment names BlockBook`() =
        runTest {
            // Arrange
            val file = File("report.csv")
            val toRows = slot<suspend (BlockBookTransaction) -> List<BlockpitRow>>()
            val timestampMillisOf = slot<(BlockBookTransaction) -> Long>()
            coEvery {
                blockpitCsvWriter.appendRows<BlockBookTransaction, BlockBookHistoryCursor>(
                    file = file,
                    fromSeconds = null,
                    timestampMillisOf = capture(timestampMillisOf),
                    toRows = capture(toRows),
                    readPage = any(),
                )
            } returns Unit
            val tx = BlockBookModelFixtures.transaction(
                value = "0.5",
                fee = "0.0001",
                inputs = listOf(BlockBookModelFixtures.input(ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(OTHER, value = "0.5")),
                call = BlockBookModelFixtures.call(),
            )
            val fee = coinAmount(coin, BigDecimal("0.0001"))
            val type = transferType(coinAmount(coin, BigDecimal("0.5")), isOutgoing = true, counterparty = OTHER)
            coEvery { txTypeDetector.detect(tx) } returns result(type, TxFeeType.Network(fee))

            // Act
            loader.writeBlockpitCsv(file, WALLET_NAME)
            val row = toRows.captured(tx).single()

            // Assert
            assertThat(timestampMillisOf.captured(tx)).isEqualTo(BlockBookModelFixtures.TIME_MILLIS)
            assertThat(row.integrationName).isEqualTo(INTEGRATION_NAME)
            assertThat(row.outgoingAsset).isEqualTo("ETH")
            assertThat(row.outgoingAmount).isEqualTo("0.5")
            assertThat(row.feeAmount).isEqualTo("0.0001")
            assertThat(row.address).isEqualTo(ADDRESS)
            assertThat(row.comment.lines().take(5)).containsExactly(
                "1. Type: Transfer (a plain transfer)",
                "2. Fee: network, 0.0001 ETH",
                "3. Yield withdrawal: none",
                "4. Provider: BlockBook",
                "5. call: present, internal: 0, token: 0",
            ).inOrder()
        }

    @Test
    fun `GIVEN a swap with one side the provider calls another way WHEN its row is made THEN the asset has the app's name`() =
        runTest {
            // Arrange
            val toRows = slot<suspend (BlockBookTransaction) -> List<BlockpitRow>>()
            coEvery {
                blockpitCsvWriter.appendRows<BlockBookTransaction, BlockBookHistoryCursor>(
                    file = any(),
                    fromSeconds = any(),
                    timestampMillisOf = any(),
                    toRows = capture(toRows),
                    readPage = any(),
                )
            } returns Unit
            val tx = BlockBookModelFixtures.transaction(
                fee = "0.0014",
                inputs = listOf(BlockBookModelFixtures.input(ADDRESS)),
                outputs = listOf(BlockBookModelFixtures.output(OTHER, value = "0")),
                tokenTransfers = listOf(
                    BlockBookModelFixtures.tokenTransfer(
                        from = ADDRESS,
                        to = OTHER,
                        amount = "1",
                        address = ADDRESS,
                        symbol = "USDt",
                        contract = USDT,
                    ),
                ),
                call = BlockBookModelFixtures.call(methodId = "0x07ed2379"),
            )
            val type = TxType.Swap(from = tokenAmount(usdt, BigDecimal.ONE), to = null)
            val fee = coinAmount(coin, BigDecimal("0.0014"))
            coEvery { txTypeDetector.detect(tx) } returns result(type, TxFeeType.Network(fee))
            every { txTypeDetector.symbolOf(USDT) } returns "USDT"

            // Act
            loader.writeBlockpitCsv(File("report.csv"), WALLET_NAME)
            val row = toRows.captured(tx).single()

            // Assert
            assertThat(row.label).isEqualTo("Withdrawal")
            assertThat(row.outgoingAsset).isEqualTo("USDT")
            assertThat(row.outgoingAmount).isEqualTo("1")
        }

    @Test
    fun `GIVEN a token of the wallet that came with a made-up one WHEN the rows are made THEN only the first has one`() =
        runTest {
            // Arrange
            val toRows = slot<suspend (BlockBookTransaction) -> List<BlockpitRow>>()
            coEvery {
                blockpitCsvWriter.appendRows<BlockBookTransaction, BlockBookHistoryCursor>(
                    file = any(),
                    fromSeconds = any(),
                    timestampMillisOf = any(),
                    toRows = capture(toRows),
                    readPage = any(),
                )
            } returns Unit
            val tx = BlockBookModelFixtures.transaction(
                inputs = listOf(BlockBookModelFixtures.input(OTHER)),
                outputs = listOf(BlockBookModelFixtures.output(SPAM, value = "0")),
                tokenTransfers = listOf(
                    received(amount = "0.0001", symbol = "USDT", contract = USDT),
                    received(amount = "69", symbol = "Visit a site to claim", contract = SPAM),
                ),
                call = BlockBookModelFixtures.call(methodId = "0x60806040"),
            )
            coEvery { txTypeDetector.detect(tx) } returns
                result(TxType.ContractCall(methodId = "0x60806040", methodName = null), TxFeeType.None)
            every { txTypeDetector.symbolOf(any()) } returns null

            // Act
            createLoader(from = null, tokens = listOf(usdt)).writeBlockpitCsv(File("report.csv"), WALLET_NAME)
            val actual = toRows.captured(tx)

            // Assert
            assertThat(actual.map { Triple(it.label, it.incomingAmount, it.incomingAsset) })
                .containsExactly(Triple("Deposit", "0.0001", "USDT"))
        }

    private fun received(amount: String, symbol: String, contract: String) = BlockBookModelFixtures.tokenTransfer(
        from = OTHER,
        to = ADDRESS,
        amount = amount,
        address = ADDRESS,
        symbol = symbol,
        contract = contract,
    )

    private fun createLoader(from: Instant?, tokens: List<CryptoCurrency.Token> = emptyList()) = BlockBookAddressLoader(
        provider = provider,
        address = ADDRESS,
        dumped = DumpFixtures.dumpedAddress(coin, tokens),
        userWalletId = USER_WALLET_ID,
        scope = detectorScope,
        from = from,
        repository = repository,
        blockpitCsvWriter = blockpitCsvWriter,
        retry = LoadRetry(maxRetries = MAX_RETRIES, baseDelayMillis = 1, jitterMillis = 0, random = Random.Default),
        txTypeDetectorFactory = txTypeDetectorFactory,
    )

    private fun page(nextPage: Int?, timestampsSeconds: List<Long> = emptyList()) = BlockBookLoadedPage(
        transactions = timestampsSeconds.mapIndexed { index, timestamp ->
            BlockBookLoadedTransaction(txid = "0x$index", blockHeight = 1_000L - index, timestampSeconds = timestamp)
        },
        nextPage = nextPage,
    )

    private fun at(epochSecond: Long): Instant = Instant.ofEpochSecond(epochSecond)

    private companion object {
        const val SPAM = "0x5555555555555555555555555555555555555555"
        const val MAX_RETRIES = 3
        const val ADDRESS = "0x35D71a34c30f618B333786Af4316c19161b261d2"
        const val OTHER = "0x91Df2cFD281f523CB2e95D3617C2705E5EA0aFD7"
        const val USDT = "0xdAC17F958D2ee523a2206206994597C13D831ec7"
        const val WALLET_NAME = "My wallet"
        val SENT_CONTRACTS = setOf("0x6982508145454ce325ddbe47a25d4ec3d2311933")
        const val INTEGRATION_NAME = "My wallet / Main account / Ethereum"
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
    }
}