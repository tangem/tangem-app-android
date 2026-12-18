package com.tangem.data.txhistory.csv

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.transactionhistory.blockchains.etherscan.EtherscanAddressHistoryProvider
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.etherscan.repository.DefaultEtherscanHistoryRepository
import com.tangem.data.txhistory.etherscan.repository.EtherscanLoadedPage
import com.tangem.data.txhistory.etherscan.repository.EtherscanLoadedTransaction
import com.tangem.data.txhistory.type.GaslessFees
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.EtherscanHistoryCursor
import com.tangem.domain.txhistory.models.EtherscanHistoryQuery
import com.tangem.domain.txhistory.models.EtherscanLoadState
import com.tangem.domain.txhistory.models.EtherscanLoadStates
import com.tangem.domain.txhistory.models.EtherscanTransactionsPage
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
import java.time.Instant
import kotlin.random.Random

internal class EtherscanAddressLoaderTest {

    private val repository: DefaultEtherscanHistoryRepository = mockk()
    private val provider: EtherscanAddressHistoryProvider = mockk()
    private val blockpitCsvWriter: BlockpitCsvWriter = mockk()
    private val txTypeDetector: TxTypeDetector = mockk()
    private val txTypeDetectorFactory: TxTypeDetector.Factory = mockk()
    private val detectorScope: CoroutineScope = TestScope()

    private val coin = DumpFixtures.coin(Blockchain.Ethereum)
    private val network = coin.network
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
        val usdc = DumpFixtures.token(network = network, contractAddress = USDC, symbol = "USDC", decimals = 6)
        val created = createLoader(from = null, tokens = listOf(usdc))

        // Assert
        assertThat(created.txTypeDetector).isSameInstanceAs(txTypeDetector)
        verify(exactly = 1) {
            txTypeDetectorFactory.create(
                TxTypeContext(
                    address = ADDRESS,
                    coin = coin,
                    userWalletId = USER_WALLET_ID,
                    scope = detectorScope,
                    tokens = listOf(usdc),
                ),
            )
        }
    }

    @Test
    fun `GIVEN no list started WHEN load THEN each list is loaded from the latest block until it is exhausted`() =
        runTest {
            // Arrange
            stubStates(NOT_STARTED, NOT_STARTED, NOT_STARTED)
            coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) } returns page(500L)
            coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 500L) } returns page(null)
            coEvery { repository.loadTokenTransfersPage(provider, network, ADDRESS, null) } returns page(null)
            coEvery { repository.loadInternalTransactionsPage(provider, network, ADDRESS, null) } returns page(300L)
            coEvery { repository.loadInternalTransactionsPage(provider, network, ADDRESS, 300L) } returns page(100L)
            coEvery { repository.loadInternalTransactionsPage(provider, network, ADDRESS, 100L) } returns page(null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 1) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) }
            coVerify(exactly = 1) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 500L) }
            coVerify(exactly = 1) { repository.loadTokenTransfersPage(provider, network, ADDRESS, null) }
            coVerify(exactly = 1) { repository.loadInternalTransactionsPage(provider, network, ADDRESS, null) }
            coVerify(exactly = 1) { repository.loadInternalTransactionsPage(provider, network, ADDRESS, 300L) }
            coVerify(exactly = 1) { repository.loadInternalTransactionsPage(provider, network, ADDRESS, 100L) }
        }

    @Test
    fun `GIVEN a list in progress WHEN load THEN it goes on from its next end block`() = runTest {
        // Arrange
        stubStates(EtherscanLoadState.InProgress(nextEndBlock = 700L), COMPLETED, COMPLETED)
        coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 700L) } returns page(null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 1) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 700L) }
        coVerify(exactly = 0) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) }
    }

    @Test
    fun `GIVEN every list completed WHEN load THEN nothing is asked of the explorer`() = runTest {
        // Arrange
        stubStates(COMPLETED, COMPLETED, COMPLETED)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 0) { repository.loadNormalTransactionsPage(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.loadTokenTransfersPage(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.loadInternalTransactionsPage(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a page that fails twice WHEN load THEN it is asked again after growing pauses and the list is loaded`() =
        runTest {
            // Arrange
            stubStates(NOT_STARTED, COMPLETED, COMPLETED)
            coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) } throws
                IllegalStateException("rate limit") andThenThrows IllegalStateException("rate limit") andThen page(null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 3) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) }
            assertThat(currentTime).isEqualTo(3L)
        }

    @Test
    fun `GIVEN a later page that fails once WHEN load THEN only that page is asked again`() = runTest {
        // Arrange
        stubStates(NOT_STARTED, COMPLETED, COMPLETED)
        coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) } returns page(500L)
        coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 500L) } throws
            IllegalStateException("rate limit") andThen page(null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 1) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) }
        coVerify(exactly = 2) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 500L) }
    }

    @Test
    fun `GIVEN a later page that fails on every try WHEN load THEN it gives up after max retries and keeps what was stored`() =
        runTest {
            // Arrange
            stubStates(NOT_STARTED, COMPLETED, COMPLETED)
            coEvery {
                repository.loadNormalTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    endBlock = null,
                )
            } returns page(500L)
            coEvery {
                repository.loadNormalTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    endBlock = 500L,
                )
            } throws IllegalStateException("rate limit")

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
                repository.loadNormalTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    endBlock = null,
                )
            }
            coVerify(exactly = MAX_RETRIES + 1) {
                repository.loadNormalTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    endBlock = 500L,
                )
            }
            verify(exactly = 0) { repository.clearAll() }
        }

    @Test
    fun `GIVEN a page that keeps failing WHEN the caller is cancelled THEN the retrying stops`() = runTest {
        // Arrange
        stubStates(NOT_STARTED, COMPLETED, COMPLETED)
        coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) } throws
            IllegalStateException("rate limit")
        val loading = launch { loader.load() }

        // Act
        advanceTimeBy(2L)
        loading.cancelAndJoin()

        // Assert
        coVerify(exactly = 2) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) }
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
            stubStates(NOT_STARTED, COMPLETED, COMPLETED)
            coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) } returns
                page(500L, *model.pageTimestampsSeconds.toLongArray())
            coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 500L) } returns page(null)

            // Act
            createLoader(from = model.from).load()

            // Assert
            coVerify(exactly = if (model.isNextPageAsked) 1 else 0) {
                repository.loadNormalTransactionsPage(provider, network, ADDRESS, 500L)
            }
        }

        private fun provideTestModels() = listOf(
            PeriodModel(from = null, pageTimestampsSeconds = listOf(2_000L, 10L), isNextPageAsked = true),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = listOf(2_000L, 1_500L), isNextPageAsked = true),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = listOf(2_000L, 1_000L), isNextPageAsked = true),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = listOf(2_000L, 999L), isNextPageAsked = false),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = listOf(999L, 2_000L), isNextPageAsked = false),
            PeriodModel(from = at(1_000L), pageTimestampsSeconds = emptyList(), isNextPageAsked = true),
        )
    }

    @Test
    fun `GIVEN a period WHEN a list passes its start THEN the other lists go on until they pass it too`() = runTest {
        // Arrange
        stubStates(NOT_STARTED, NOT_STARTED, NOT_STARTED)
        coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, null) } returns
            page(500L, 900L)
        coEvery { repository.loadTokenTransfersPage(provider, network, ADDRESS, null) } returns
            page(400L, 2_000L)
        coEvery { repository.loadTokenTransfersPage(provider, network, ADDRESS, 400L) } returns
            page(300L, 1_500L)
        coEvery { repository.loadTokenTransfersPage(provider, network, ADDRESS, 300L) } returns
            page(200L, 800L)
        coEvery { repository.loadInternalTransactionsPage(provider, network, ADDRESS, null) } returns page(null, 2_000L)

        // Act
        createLoader(from = at(1_000L)).load()

        // Assert
        coVerify(exactly = 0) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 500L) }
        coVerify(exactly = 1) { repository.loadTokenTransfersPage(provider, network, ADDRESS, 300L) }
        coVerify(exactly = 0) { repository.loadTokenTransfersPage(provider, network, ADDRESS, 200L) }
        coVerify(exactly = 1) { repository.loadInternalTransactionsPage(provider, network, ADDRESS, null) }
    }

    @Test
    fun `GIVEN a period and a list in progress WHEN load THEN it asks the stored next page and stops past the start`() =
        runTest {
            // Arrange
            stubStates(EtherscanLoadState.InProgress(nextEndBlock = 700L), COMPLETED, COMPLETED)
            coEvery { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 700L) } returns
                page(600L, 500L)

            // Act
            createLoader(from = at(1_000L)).load()

            // Assert
            coVerify(exactly = 1) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 700L) }
            coVerify(exactly = 0) { repository.loadNormalTransactionsPage(provider, network, ADDRESS, 600L) }
        }

    @Test
    fun `GIVEN a period WHEN writeBlockpitCsv THEN the writer gets the file, the coin, the period and the stored pages`() =
        runTest {
            // Arrange
            val file = File("report.csv")
            val readPage = slot<suspend (EtherscanHistoryCursor?) -> EtherscanTransactionsPage>()
            val storedPage = EtherscanTransactionsPage(transactions = emptyList(), nextCursor = null)
            val cursor = EtherscanHistoryCursor(toBlock = 500L)
            coEvery {
                blockpitCsvWriter.append(
                    file = file,
                    coin = coin,
                    fromSeconds = 1_000L,
                    integrationName = INTEGRATION_NAME,
                    address = ADDRESS,
                    detectType = any(),
                    symbolOf = any(),
                    isWalletToken = any(),
                    readPage = capture(readPage),
                )
            } returns Unit
            coEvery { repository.getTransactionsPage(any(), cursor, any()) } returns storedPage

            // Act
            createLoader(from = at(1_000L)).writeBlockpitCsv(file, WALLET_NAME)
            val actual = readPage.captured(cursor)

            // Assert
            assertThat(actual).isEqualTo(storedPage)
            coVerify(exactly = 1) {
                repository.getTransactionsPage(
                    query = EtherscanHistoryQuery(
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
    fun `GIVEN no period WHEN writeBlockpitCsv THEN the writer gets no period start`() = runTest {
        // Arrange
        val file = File("report.csv")
        coEvery {
            blockpitCsvWriter.append(file, coin, null, INTEGRATION_NAME, ADDRESS, any(), any(), any(), any())
        } returns Unit

        // Act
        loader.writeBlockpitCsv(file, WALLET_NAME)

        // Assert
        coVerify(exactly = 1) {
            blockpitCsvWriter.append(file, coin, null, INTEGRATION_NAME, ADDRESS, any(), any(), any(), any())
        }
    }

    @Test
    fun `GIVEN a token the app knows WHEN writeBlockpitCsv THEN the writer names it as the detector does`() = runTest {
        // Arrange
        val symbolOf = slot<(String) -> String?>()
        coEvery {
            blockpitCsvWriter.append(any(), any(), any(), any(), any(), any(), capture(symbolOf), any(), any())
        } returns Unit
        every { txTypeDetector.symbolOf(USDC) } returns "USDC"

        // Act
        loader.writeBlockpitCsv(File("report.csv"), WALLET_NAME)
        val actual = symbolOf.captured(USDC)

        // Assert
        assertThat(actual).isEqualTo("USDC")
    }

    @Test
    fun `GIVEN tokens of the user WHEN writeBlockpitCsv THEN they vouch for the token of a gasless fee`() = runTest {
        // Arrange
        val usdc = DumpFixtures.token(network = network, contractAddress = USDC, symbol = "USDC", decimals = 6)
        coEvery {
            blockpitCsvWriter.append(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns Unit

        // Act
        createLoader(from = null, tokens = listOf(usdc)).writeBlockpitCsv(File("report.csv"), WALLET_NAME)

        // Assert
        coVerify(exactly = 1) { txTypeDetector.gaslessFees(userTokens = listOf(usdc)) }
    }

    @Test
    fun `GIVEN tokens added and tokens sent WHEN writeBlockpitCsv THEN both are the wallet's for the writer`() = runTest {
        // Arrange
        val isWalletToken = slot<(String) -> Boolean>()
        val usdc = DumpFixtures.token(network = network, contractAddress = USDC, symbol = "USDC", decimals = 6)
        coEvery {
            blockpitCsvWriter.append(
                file = any(),
                coin = any(),
                fromSeconds = any(),
                integrationName = any(),
                address = any(),
                detectType = any(),
                symbolOf = any(),
                isWalletToken = capture(isWalletToken),
                readPage = any(),
            )
        } returns Unit

        // Act
        createLoader(from = null, tokens = listOf(usdc)).writeBlockpitCsv(File("report.csv"), WALLET_NAME)
        val actual = (SENT_CONTRACTS + USDC.uppercase().replaceFirst("0X", "0x") + SPAM)
            .filter(isWalletToken.captured)

        // Assert
        assertThat(actual).containsExactlyElementsIn(SENT_CONTRACTS + USDC.uppercase().replaceFirst("0X", "0x"))
    }

    private fun createLoader(
        from: Instant?,
        tokens: List<CryptoCurrency.Token> = emptyList(),
    ) = EtherscanAddressLoader(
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

    private fun stubStates(normal: EtherscanLoadState, token: EtherscanLoadState, internal: EtherscanLoadState) {
        coEvery { repository.getLoadStates(network, ADDRESS) } returns
            EtherscanLoadStates(normal = normal, token = token, internal = internal)
    }

    private fun page(nextEndBlock: Long?, vararg timestampsSeconds: Long) = EtherscanLoadedPage(
        transactions = timestampsSeconds.mapIndexed { index, timestamp ->
            EtherscanLoadedTransaction(hash = "0x$index", blockNumber = 1_000L - index, timestampSeconds = timestamp)
        },
        nextEndBlock = nextEndBlock,
    )

    private fun at(epochSecond: Long): Instant = Instant.ofEpochSecond(epochSecond)

    data class PeriodModel(val from: Instant?, val pageTimestampsSeconds: List<Long>, val isNextPageAsked: Boolean)

    private companion object {
        const val SPAM = "0x5555555555555555555555555555555555555555"
        const val MAX_RETRIES = 3
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val USDC = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val WALLET_NAME = "My wallet"
        const val INTEGRATION_NAME = "My wallet / Main account / Ethereum"
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
        val SENT_CONTRACTS = setOf("0x6982508145454ce325ddbe47a25d4ec3d2311933")
        val NOT_STARTED = EtherscanLoadState.NotStarted
        val COMPLETED = EtherscanLoadState.Completed
    }
}