package com.tangem.data.txhistory.csv

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressHistoryProvider
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.xrp.XrpModelFixtures
import com.tangem.data.txhistory.xrp.repository.DefaultXrpHistoryRepository
import com.tangem.data.txhistory.xrp.repository.XrpLoadedPage
import com.tangem.data.txhistory.xrp.repository.XrpLoadedTransaction
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.csv.blockpit.BlockpitPage
import com.tangem.data.txhistory.csv.blockpit.BlockpitRow
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.data.txhistory.type.result
import com.tangem.data.txhistory.type.transferType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.XrpHistoryCursor
import com.tangem.domain.txhistory.models.XrpHistoryQuery
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.domain.txhistory.models.XrpTransactionsPage
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.domain.txhistory.models.XrpLoadState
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

internal class XrpAddressLoaderTest {

    private val repository: DefaultXrpHistoryRepository = mockk()
    private val provider: XrpAddressHistoryProvider = mockk()
    private val blockpitCsvWriter: BlockpitCsvWriter = mockk()
    private val txTypeDetector: TxTypeDetector = mockk()
    private val txTypeDetectorFactory: TxTypeDetector.Factory = mockk()
    private val detectorScope: CoroutineScope = TestScope()

    private val coin = DumpFixtures.coin(Blockchain.XRP)
    private val network = coin.network
    private val loader = run {
        every { txTypeDetectorFactory.create(any()) } returns txTypeDetector
        createLoader(from = null)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, provider, blockpitCsvWriter, txTypeDetector, txTypeDetectorFactory)
        every { txTypeDetectorFactory.create(any()) } returns txTypeDetector
    }

    @Test
    fun `GIVEN loader of an address WHEN created THEN it owns the detector of that address coin wallet and tokens`() {
        // Act
        val rlusd = DumpFixtures.token(network = network, contractAddress = RLUSD, symbol = "RLUSD", decimals = 15)
        val created = createLoader(from = null, tokens = listOf(rlusd))

        // Assert
        assertThat(created.txTypeDetector).isSameInstanceAs(txTypeDetector)
        verify(exactly = 1) {
            txTypeDetectorFactory.create(
                TxTypeContext(
                    address = ADDRESS,
                    coin = coin,
                    userWalletId = USER_WALLET_ID,
                    scope = detectorScope,
                    tokens = listOf(rlusd),
                ),
            )
        }
    }

    @Test
    fun `GIVEN no page loaded WHEN load THEN the pages are loaded from the first until the list is exhausted`() =
        runTest {
            // Arrange
            coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.NotStarted
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } returns page(nextMarker = "m2")
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, "m2") } returns page(nextMarker = "m3")
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, "m3") } returns page(nextMarker = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, "m2") }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, "m3") }
        }

    @Test
    fun `GIVEN a list in progress WHEN load THEN it goes on from its next page`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.InProgress(marker = "m4")
        coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, "m4") } returns page(nextMarker = null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, "m4") }
        coVerify(exactly = 0) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
    }

    @Test
    fun `GIVEN the list completed WHEN load THEN nothing is asked of the node`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.Completed

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 0) { repository.loadTransactionsPage(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN a page that fails twice WHEN load THEN it is asked again after growing pauses and the list is loaded`() =
        runTest {
            // Arrange
            coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.NotStarted
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } throws
                IllegalStateException("rate limit") andThenThrows
                IllegalStateException("rate limit") andThen
                page(nextMarker = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 3) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
            assertThat(currentTime).isEqualTo(3L)
        }

    @Test
    fun `GIVEN a later page that fails once WHEN load THEN only that page is asked again`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.NotStarted
        coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } returns page(nextMarker = "m2")
        coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, "m2") } throws
            IllegalStateException("timeout") andThen
            page(nextMarker = null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, ADDRESS, null) }
        coVerify(exactly = 2) { repository.loadTransactionsPage(provider, network, ADDRESS, "m2") }
    }

    @Test
    fun `GIVEN a later page that fails on every try WHEN load THEN it gives up after max retries and keeps what was stored`() =
        runTest {
            // Arrange
            coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.NotStarted
            coEvery {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    marker = null,
                )
            } returns page(nextMarker = "m2")
            coEvery {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    marker = "m2",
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
                    marker = null,
                )
            }
            coVerify(exactly = MAX_RETRIES + 1) {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = ADDRESS,
                    marker = "m2",
                )
            }
            verify(exactly = 0) { repository.clearAll() }
        }

    @Test
    fun `GIVEN a page that keeps failing WHEN the caller is cancelled THEN the retrying stops`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.NotStarted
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
            coEvery { repository.getLoadState(network, ADDRESS) } returns XrpLoadState.NotStarted
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, null) } returns
                page(nextMarker = "m2", timestampsSeconds = model.pageTimestampsSeconds)
            coEvery { repository.loadTransactionsPage(provider, network, ADDRESS, "m2") } returns page(nextMarker = null)

            // Act
            periodLoader.load()

            // Assert
            coVerify(exactly = if (model.isNextPageAsked) 1 else 0) {
                repository.loadTransactionsPage(provider, network, ADDRESS, "m2")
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
            val readPage = slot<suspend (XrpHistoryCursor?) -> BlockpitPage<XrpTransaction, XrpHistoryCursor>>()
            val tx = XrpModelFixtures.transaction(hash = "A")
            val cursor = XrpHistoryCursor(toLedgerIndex = 500L)
            val next = XrpHistoryCursor(toLedgerIndex = 300L)
            coEvery {
                blockpitCsvWriter.appendRows<XrpTransaction, XrpHistoryCursor>(
                    file = file,
                    fromSeconds = 1_000L,
                    timestampMillisOf = any(),
                    toRows = any(),
                    readPage = capture(readPage),
                )
            } returns Unit
            coEvery { repository.getTransactionsPage(any(), cursor, any()) } returns
                XrpTransactionsPage(transactions = listOf(tx), nextCursor = next)

            // Act
            createLoader(from = at(1_000L)).writeBlockpitCsv(file, WALLET_NAME)
            val actual = readPage.captured(cursor)

            // Assert
            assertThat(actual).isEqualTo(BlockpitPage(transactions = listOf(tx), nextCursor = next))
            coVerify(exactly = 1) {
                repository.getTransactionsPage(
                    query = XrpHistoryQuery(coin = coin, address = ADDRESS),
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
            blockpitCsvWriter.appendRows<XrpTransaction, XrpHistoryCursor>(file, null, any(), any(), any())
        } returns Unit

        // Act
        loader.writeBlockpitCsv(file, WALLET_NAME)

        // Assert
        coVerify(exactly = 1) {
            blockpitCsvWriter.appendRows<XrpTransaction, XrpHistoryCursor>(file, null, any(), any(), any())
        }
    }

    @Test
    fun `GIVEN a transaction WHEN its row is made THEN the detector types it and the comment names the ledger`() =
        runTest {
            // Arrange
            val file = File("report.csv")
            val toRows = slot<suspend (XrpTransaction) -> List<BlockpitRow>>()
            val timestampMillisOf = slot<(XrpTransaction) -> Long?>()
            coEvery {
                blockpitCsvWriter.appendRows<XrpTransaction, XrpHistoryCursor>(
                    file = file,
                    fromSeconds = null,
                    timestampMillisOf = capture(timestampMillisOf),
                    toRows = capture(toRows),
                    readPage = any(),
                )
            } returns Unit
            val tx = XrpModelFixtures.xrpSent(amount = "1.044314", fee = "0.005061")
            val fee = coinAmount(coin, BigDecimal("0.005061"))
            val type = transferType(
                amount = coinAmount(coin, XrpModelFixtures.xrp("1.044314")),
                isOutgoing = true,
                counterparty = XrpModelFixtures.OTHER,
            )
            coEvery { txTypeDetector.detect(tx) } returns result(type, TxFeeType.Network(fee))

            // Act
            loader.writeBlockpitCsv(file, WALLET_NAME)
            val row = toRows.captured(tx).single()

            // Assert
            assertThat(timestampMillisOf.captured(tx)).isEqualTo(XrpModelFixtures.TIME_MILLIS)
            assertThat(timestampMillisOf.captured(tx.copy(timestampMillis = null))).isNull()
            assertThat(row.integrationName).isEqualTo(INTEGRATION_NAME)
            assertThat(row.outgoingAsset).isEqualTo("XRP")
            assertThat(row.outgoingAmount).isEqualTo("1.044314")
            assertThat(row.feeAmount).isEqualTo("0.005061")
            assertThat(row.address).isEqualTo(ADDRESS)
            assertThat(row.comment.lines().take(5)).containsExactly(
                "1. Type: Transfer (a plain transfer)",
                "2. Fee: network, 0.005061 XRP",
                "3. Yield withdrawal: none",
                "4. Provider: XRP Ledger (rippled)",
                "5. type Payment, result tesSUCCESS, objects of the address: account 1, trust line 0, offer 0",
            ).inOrder()
        }

    @Test
    fun `GIVEN an issued currency the app knows WHEN its row is made THEN the asset has the app's name`() = runTest {
        // Arrange
        val toRows = slot<suspend (XrpTransaction) -> List<BlockpitRow>>()
        coEvery {
            blockpitCsvWriter.appendRows<XrpTransaction, XrpHistoryCursor>(
                file = any(),
                fromSeconds = any(),
                timestampMillisOf = any(),
                toRows = capture(toRows),
                readPage = any(),
            )
        } returns Unit
        val tx = XrpModelFixtures.transaction(
            nodes = listOf(XrpModelFixtures.line(CODE, before = "0", after = "126.99")),
        )
        coEvery { txTypeDetector.detect(tx) } returns
            result(TxType.ContractCall(methodId = null, methodName = null), TxFeeType.None)
        every { txTypeDetector.symbolOf(RLUSD, isCaseSensitive = true) } returns "RLUSD-APP"

        // Act
        loader.writeBlockpitCsv(File("report.csv"), WALLET_NAME)
        val row = toRows.captured(tx).single()

        // Assert
        assertThat(row.incomingAsset).isEqualTo("RLUSD-APP")
        assertThat(row.incomingAmount).isEqualTo("126.99")
    }

    private fun createLoader(from: Instant?, tokens: List<CryptoCurrency.Token> = emptyList()) = XrpAddressLoader(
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

    private fun page(nextMarker: String?, timestampsSeconds: List<Long> = emptyList()) = XrpLoadedPage(
        transactions = timestampsSeconds.mapIndexed { index, timestamp ->
            XrpLoadedTransaction(hash = "H$index", ledgerIndex = 1_000L - index, timestampSeconds = timestamp)
        },
        nextMarker = nextMarker,
    )

    private fun at(epochSecond: Long): Instant = Instant.ofEpochSecond(epochSecond)

    private companion object {
        const val MAX_RETRIES = 3
        const val ADDRESS = "rJi7H7dvvMJgWFAfGS1DvDXV631oAPr7Wp"
        const val CODE = "524C555344000000000000000000000000000000"
        const val RLUSD = "$CODE.${XrpModelFixtures.ISSUER}"
        const val WALLET_NAME = "My wallet"
        const val INTEGRATION_NAME = "My wallet / Main account / XRP Ledger"
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
    }
}