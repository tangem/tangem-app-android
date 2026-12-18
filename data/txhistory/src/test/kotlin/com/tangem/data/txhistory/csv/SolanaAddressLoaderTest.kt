package com.tangem.data.txhistory.csv

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaAssociatedTokenAccount
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.csv.blockpit.BlockpitPage
import com.tangem.data.txhistory.csv.blockpit.BlockpitRow
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.solana.SolanaModelFixtures
import com.tangem.data.txhistory.solana.SolanaModelFixtures.RENT
import com.tangem.data.txhistory.solana.SolanaModelFixtures.WALLET_USDC
import com.tangem.data.txhistory.solana.repository.DefaultSolanaHistoryRepository
import com.tangem.data.txhistory.solana.repository.SolanaLoadedPage
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.data.txhistory.type.result
import com.tangem.data.txhistory.type.transferType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.SolanaHistoryCursor
import com.tangem.domain.txhistory.models.SolanaHistoryQuery
import com.tangem.domain.txhistory.models.SolanaLoadState
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.SolanaTransactionsPage
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.test.core.ProvideTestModels
import io.mockk.CapturingSlot
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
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

internal class SolanaAddressLoaderTest {

    private val repository: DefaultSolanaHistoryRepository = mockk()
    private val provider: SolanaAddressHistoryProvider = mockk()
    private val blockpitCsvWriter: BlockpitCsvWriter = mockk()
    private val txTypeDetector: TxTypeDetector = mockk()
    private val txTypeDetectorFactory: TxTypeDetector.Factory = mockk()
    private val detectorScope: CoroutineScope = TestScope()

    private val coin = DumpFixtures.coin(Blockchain.Solana)
    private val network = coin.network
    private val usdc = token(USDC_MINT, "USDC")
    private val jitoSol = token(JITOSOL_MINT, "JitoSOL")
    private val loader = run {
        every { txTypeDetectorFactory.create(any()) } returns txTypeDetector
        createLoader(from = null, tokens = listOf(usdc))
    }

    @BeforeEach
    fun setUp() {
        clearMocks(repository, provider, blockpitCsvWriter, txTypeDetector, txTypeDetectorFactory)
        every { txTypeDetectorFactory.create(any()) } returns txTypeDetector
        coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns Result.Success(emptyList())
        coEvery { repository.getLoadState(any(), any(), any()) } returns SolanaLoadState.NotStarted
        coEvery { repository.getSentMints(network, WALLET) } returns emptySet()
    }

    @Test
    fun `GIVEN no pages loaded WHEN load THEN the wallet is loaded from the first page until the list is exhausted`() =
        runTest {
            // Arrange
            coEvery { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) } returns
                page(next = "300:1")
            coEvery { repository.loadTransactionsPage(provider, network, WALLET, WALLET, "300:1", null) } returns
                page(next = "200:2")
            coEvery { repository.loadTransactionsPage(provider, network, WALLET, WALLET, "200:2", null) } returns
                page(next = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, "300:1", null) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, "200:2", null) }
        }

    @Test
    fun `GIVEN tokens in the dump WHEN load THEN the token accounts of those mints are asked for`() = runTest {
        // Arrange
        val tokensLoader = createLoader(from = null, tokens = listOf(usdc, jitoSol))
        coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns page(next = null)

        // Act
        tokensLoader.load()

        // Assert
        coVerify(exactly = 1) { provider.getAssociatedTokenAccounts(WALLET, listOf(USDC_MINT, JITOSOL_MINT)) }
    }

    @Test
    fun `GIVEN two tokens of one mint WHEN load THEN the mint is asked for once`() = runTest {
        // Arrange
        val tokensLoader = createLoader(from = null, tokens = listOf(usdc, token(USDC_MINT, "USDC.e")))
        coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns page(next = null)

        // Act
        tokensLoader.load()

        // Assert
        coVerify(exactly = 1) { provider.getAssociatedTokenAccounts(WALLET, listOf(USDC_MINT)) }
    }

    @Test
    fun `GIVEN tokens the wallet sent WHEN load THEN their accounts are asked for after the wallet with those of the dump`() =
        runTest {
            // Arrange
            coEvery { repository.getSentMints(network, WALLET) } returns setOf(JITOSOL_MINT, USDC_MINT)
            coEvery { provider.getAssociatedTokenAccounts(WALLET, listOf(USDC_MINT, JITOSOL_MINT)) } returns
                Result.Success(listOf(tokenAccount(TOKEN_ACCOUNT), tokenAccount(OTHER_TOKEN_ACCOUNT)))
            coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns
                page(next = null)

            // Act
            loader.load()

            // Assert
            coVerifyOrder {
                repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null)
                repository.getSentMints(network, WALLET)
                provider.getAssociatedTokenAccounts(WALLET, listOf(USDC_MINT, JITOSOL_MINT))
                repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, null)
                repository.loadTransactionsPage(provider, network, WALLET, OTHER_TOKEN_ACCOUNT, null, null)
            }
        }

    @Test
    fun `GIVEN no tokens in the dump WHEN load THEN the token accounts are not asked for and only the wallet is loaded`() =
        runTest {
            // Arrange
            val coinLoader = createLoader(from = null, tokens = emptyList())
            coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns
                page(next = null)

            // Act
            coinLoader.load()

            // Assert
            coVerify(exactly = 0) { provider.getAssociatedTokenAccounts(any(), any()) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) }
        }

    @Test
    fun `GIVEN token accounts WHEN load THEN the wallet goes first and each token account is loaded under the wallet`() =
        runTest {
            // Arrange
            coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns Result.Success(
                listOf(tokenAccount(TOKEN_ACCOUNT), tokenAccount(OTHER_TOKEN_ACCOUNT)),
            )
            coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns
                page(next = null)

            // Act
            loader.load()

            // Assert
            coVerifyOrder {
                repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null)
                repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, null)
                repository.loadTransactionsPage(provider, network, WALLET, OTHER_TOKEN_ACCOUNT, null, null)
            }
        }

    @Test
    fun `GIVEN the wallet among its token accounts and a repeated account WHEN load THEN every account is loaded once`() =
        runTest {
            // Arrange
            coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns Result.Success(
                listOf(tokenAccount(WALLET), tokenAccount(TOKEN_ACCOUNT), tokenAccount(TOKEN_ACCOUNT)),
            )
            coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns
                page(next = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) }
            coVerify(exactly = 1) {
                repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, null)
            }
        }

    @Test
    fun `GIVEN a list in progress WHEN load THEN it goes on from its token`() = runTest {
        // Arrange
        coEvery { repository.getLoadState(network, WALLET, WALLET) } returns SolanaLoadState.InProgress("300:1")
        coEvery { repository.loadTransactionsPage(provider, network, WALLET, WALLET, "300:1", null) } returns
            page(next = null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, "300:1", null) }
        coVerify(exactly = 0) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) }
    }

    @Test
    fun `GIVEN the wallet completed and a token account not WHEN load THEN only the token account is asked`() =
        runTest {
        // Arrange
        coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns
            Result.Success(listOf(tokenAccount(TOKEN_ACCOUNT)))
        coEvery { repository.getLoadState(network, WALLET, WALLET) } returns SolanaLoadState.Completed
        coEvery { repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, null) } returns
            page(next = null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 0) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, any(), any()) }
        coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, null) }
    }

    @Test
    fun `GIVEN a page that fails twice WHEN load THEN it is asked again after growing pauses and the list is loaded`() =
        runTest {
            // Arrange
            coEvery { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) } throws
                IllegalStateException("rate limit") andThenThrows
                IllegalStateException("rate limit") andThen
                page(next = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = 3) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) }
            assertThat(currentTime).isEqualTo(3L)
        }

    @Test
    fun `GIVEN token accounts that fail once WHEN load THEN they are asked again and their pages are loaded`() = runTest {
        // Arrange
        coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns
            Result.Failure(BlockchainSdkError.CustomError("no network")) andThen
            Result.Success(listOf(tokenAccount(TOKEN_ACCOUNT)))
        coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns page(next = null)

        // Act
        loader.load()

        // Assert
        coVerify(exactly = 2) { provider.getAssociatedTokenAccounts(WALLET, any()) }
        coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, null) }
        assertThat(currentTime).isEqualTo(1L)
    }

    @Test
    fun `GIVEN a token account page that fails on every try WHEN load THEN it gives up after max retries and keeps what was stored`() =
        runTest {
            // Arrange
            coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns
                Result.Success(listOf(tokenAccount(TOKEN_ACCOUNT)))
            coEvery {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = WALLET,
                    account = WALLET,
                    paginationToken = null,
                    fromTimeSeconds = null,
                )
            } returns
                page(next = null)
            coEvery {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = WALLET,
                    account = TOKEN_ACCOUNT,
                    paginationToken = null,
                    fromTimeSeconds = null,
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
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = WALLET,
                    account = WALLET,
                    paginationToken = null,
                    fromTimeSeconds = null,
                )
            }
            coVerify(exactly = MAX_RETRIES + 1) {
                repository.loadTransactionsPage(
                    provider = provider,
                    network = network,
                    address = WALLET,
                    account = TOKEN_ACCOUNT,
                    paginationToken = null,
                    fromTimeSeconds = null,
                )
            }
            verify(exactly = 0) { repository.clearAll() }
        }

    @Test
    fun `GIVEN token accounts that fail on every try WHEN load THEN the wallet is loaded and the token accounts are skipped`() =
        runTest {
            // Arrange
            coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns
                Result.Failure(BlockchainSdkError.CustomError("no network"))
            coEvery { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) } returns
                page(next = null)

            // Act
            loader.load()

            // Assert
            coVerify(exactly = MAX_RETRIES + 1) { provider.getAssociatedTokenAccounts(WALLET, any()) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 1) { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, null) }
        }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Period {

        @ParameterizedTest
        @ProvideTestModels
        fun `period start goes to the node as seconds with every page of every list`(model: PeriodModel) = runTest {
            // Arrange
            val periodLoader = createLoader(from = model.from, tokens = listOf(usdc))
            coEvery { provider.getAssociatedTokenAccounts(WALLET, any()) } returns
                Result.Success(listOf(tokenAccount(TOKEN_ACCOUNT)))
            coEvery { repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, any()) } returns
                page(next = "300:1")
            coEvery { repository.loadTransactionsPage(provider, network, WALLET, WALLET, "300:1", any()) } returns
                page(next = null)
            coEvery { repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, any()) } returns
                page(next = null)

            // Act
            periodLoader.load()

            // Assert
            coVerify(exactly = 1) {
                repository.loadTransactionsPage(provider, network, WALLET, WALLET, null, model.expectedSeconds)
            }
            coVerify(exactly = 1) {
                repository.loadTransactionsPage(provider, network, WALLET, WALLET, "300:1", model.expectedSeconds)
            }
            coVerify(exactly = 1) {
                repository.loadTransactionsPage(provider, network, WALLET, TOKEN_ACCOUNT, null, model.expectedSeconds)
            }
        }

        private fun provideTestModels() = listOf(
            PeriodModel(from = null, expectedSeconds = null),
            PeriodModel(from = Instant.ofEpochSecond(1_000L), expectedSeconds = 1_000L),
            PeriodModel(from = Instant.ofEpochSecond(1_787_052_699L), expectedSeconds = 1_787_052_699L),
        )
    }

    data class PeriodModel(val from: Instant?, val expectedSeconds: Long?)

    @Test
    fun `GIVEN loader of an address WHEN created THEN it owns the detector of that address coin wallet and tokens`() {
        // Act
        val created = createLoader(from = null, tokens = listOf(usdc))

        // Assert
        assertThat(created.txTypeDetector).isSameInstanceAs(txTypeDetector)
        verify(exactly = 1) {
            txTypeDetectorFactory.create(
                TxTypeContext(
                    address = WALLET,
                    coin = coin,
                    userWalletId = USER_WALLET_ID,
                    scope = detectorScope,
                    tokens = listOf(usdc),
                ),
            )
        }
    }

    @Test
    fun `GIVEN a period WHEN writeBlockpitCsv THEN the writer gets the file, the period and the stored pages`() =
        runTest {
            // Arrange
            val file = File("report.csv")
            val readPage =
                slot<suspend (SolanaHistoryCursor?) -> BlockpitPage<SolanaTransaction, SolanaHistoryCursor>>()
            val tx = SolanaModelFixtures.solSent()
            val cursor = SolanaHistoryCursor(toSlot = 500L)
            val next = SolanaHistoryCursor(toSlot = 300L)
            coEvery {
                blockpitCsvWriter.appendRows<SolanaTransaction, SolanaHistoryCursor>(
                    file = file,
                    fromSeconds = 1_000L,
                    timestampMillisOf = any(),
                    toRows = any(),
                    readPage = capture(readPage),
                )
            } returns Unit
            coEvery { repository.getSentMints(network, WALLET) } returns setOf(JITOSOL_MINT)
            coEvery { repository.getTransactionsPage(any(), cursor, any()) } returns
                SolanaTransactionsPage(transactions = listOf(tx), nextCursor = next)

            // Act
            createLoader(
                from = Instant.ofEpochSecond(1_000L),
                tokens = listOf(usdc),
            ).writeBlockpitCsv(file, WALLET_NAME)
            val actual = readPage.captured(cursor)

            // Assert
            assertThat(actual).isEqualTo(BlockpitPage(transactions = listOf(tx), nextCursor = next))
            coVerify(exactly = 1) {
                repository.getTransactionsPage(
                    query = SolanaHistoryQuery(
                        coin = coin,
                        address = WALLET,
                        tokens = setOf(usdc),
                        sentMints = setOf(JITOSOL_MINT),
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
            blockpitCsvWriter.appendRows<SolanaTransaction, SolanaHistoryCursor>(file, null, any(), any(), any())
        } returns Unit

        // Act
        loader.writeBlockpitCsv(file, WALLET_NAME)

        // Assert
        coVerify(exactly = 1) {
            blockpitCsvWriter.appendRows<SolanaTransaction, SolanaHistoryCursor>(file, null, any(), any(), any())
        }
    }

    @Test
    fun `GIVEN a sent token that came back with a made-up one WHEN the rows are made THEN only the first has one`() =
        runTest {
            // Arrange
            val toRows = slot<suspend (SolanaTransaction) -> List<BlockpitRow>>()
            stubWriter(slot(), toRows)
            coEvery { repository.getSentMints(network, WALLET) } returns setOf(USDC_MINT)
            val tx = SolanaModelFixtures.transaction(
                accounts = listOf(
                    SolanaModelFixtures.account(0, SolanaModelFixtures.OTHER, pre = "1", post = "0.999995", isSigner = true),
                    SolanaModelFixtures.account(1, SolanaModelFixtures.WALLET_USDC, pre = "0.002", post = "0.002"),
                    SolanaModelFixtures.account(2, SolanaModelFixtures.WALLET_BSOL, pre = "0.002", post = "0.002"),
                ),
                instructions = emptyList(),
                pre = listOf(
                    SolanaModelFixtures.tokenBalance(1, USDC_MINT, WALLET, "1.000000"),
                    SolanaModelFixtures.tokenBalance(2, SolanaModelFixtures.BSOL_MINT, WALLET, "0.000000"),
                ),
                post = listOf(
                    SolanaModelFixtures.tokenBalance(1, USDC_MINT, WALLET, "1.000100"),
                    SolanaModelFixtures.tokenBalance(2, SolanaModelFixtures.BSOL_MINT, WALLET, "69.000000"),
                ),
            )
            coEvery { txTypeDetector.detect(tx) } returns
                result(TxType.ContractCall(methodId = null, methodName = null), TxFeeType.None)
            every { txTypeDetector.symbolOf(any(), any()) } returns null

            // Act
            loader.writeBlockpitCsv(File("report.csv"), WALLET_NAME)
            val actual = toRows.captured(tx)

            // Assert
            assertThat(actual.map { Triple(it.label, it.incomingAmount, it.incomingAsset) })
                .containsExactly(Triple("Deposit", "0.0001", USDC_MINT))
        }

    @Test
    fun `GIVEN a transaction WHEN its row is made THEN the detector types it and the comment names Alchemy`() =
        runTest {
            // Arrange
            val toRows = slot<suspend (SolanaTransaction) -> List<BlockpitRow>>()
            val timestampMillisOf = slot<(SolanaTransaction) -> Long?>()
            stubWriter(timestampMillisOf, toRows)
            val tx = SolanaModelFixtures.solSent(amount = "0.5", fee = "0.000005")
            val fee = coinAmount(coin, SolanaModelFixtures.sol("0.000005"))
            val type = transferType(
                amount = coinAmount(coin, SolanaModelFixtures.sol("0.5")),
                isOutgoing = true,
                counterparty = SolanaModelFixtures.OTHER,
            )
            coEvery { txTypeDetector.detect(tx) } returns result(type, TxFeeType.Network(fee))

            // Act
            loader.writeBlockpitCsv(File("report.csv"), WALLET_NAME)
            val row = toRows.captured(tx).single()

            // Assert
            assertThat(timestampMillisOf.captured(tx)).isEqualTo(SolanaModelFixtures.TIME_MILLIS)
            assertThat(timestampMillisOf.captured(tx.copy(timestampMillis = null))).isNull()
            assertThat(row.integrationName).isEqualTo("$WALLET_NAME / Main account / ${coin.network.name}")
            assertThat(row.outgoingAsset).isEqualTo(coin.symbol)
            assertThat(row.outgoingAmount).isEqualTo("0.5")
            assertThat(row.feeAmount).isEqualTo("0.000005")
            assertThat(row.address).isEqualTo(WALLET)
            assertThat(row.trxId).isEqualTo("sig")
            assertThat(row.comment.lines().take(5)).containsExactly(
                "1. Type: Transfer (a plain transfer)",
                "2. Fee: network, 0.000005 SOL",
                "3. Yield withdrawal: none",
                "4. Provider: Alchemy",
                "5. instructions 1, inner calls 0, tokens with a balance change 0",
            ).inOrder()
        }

    @Test
    fun `GIVEN tokens the app knows and one it does not WHEN rows are made THEN each asset has its name or its mint`() =
        runTest {
            // Arrange
            val toRows = slot<suspend (SolanaTransaction) -> List<BlockpitRow>>()
            stubWriter(slot<(SolanaTransaction) -> Long?>(), toRows)
            every { txTypeDetector.symbolOf(any(), isCaseSensitive = true) } returns null
            every { txTypeDetector.symbolOf(SolanaModelFixtures.USDC_MINT, isCaseSensitive = true) } returns "USDC"
            coEvery { txTypeDetector.detect(any<SolanaTransaction>()) } returns
                result(TxType.ContractCall(methodId = null, methodName = null), TxFeeType.None)
            val sentUsdc = tokenSent(SolanaModelFixtures.USDC_MINT)
            val sentBsol = tokenSent(SolanaModelFixtures.BSOL_MINT)

            // Act
            loader.writeBlockpitCsv(File("report.csv"), WALLET_NAME)
            val usdcRow = toRows.captured(sentUsdc).single()
            val bsolRow = toRows.captured(sentBsol).single()

            // Assert
            assertThat(usdcRow.outgoingAsset).isEqualTo("USDC")
            assertThat(bsolRow.outgoingAsset).isEqualTo(SolanaModelFixtures.BSOL_MINT)
            assertThat(usdcRow.outgoingAmount).isEqualTo("6")
        }

    private fun stubWriter(
        timestampMillisOf: CapturingSlot<(SolanaTransaction) -> Long?>,
        toRows: CapturingSlot<suspend (SolanaTransaction) -> List<BlockpitRow>>,
    ) {
        coEvery {
            blockpitCsvWriter.appendRows<SolanaTransaction, SolanaHistoryCursor>(
                file = any(),
                fromSeconds = any(),
                timestampMillisOf = capture(timestampMillisOf),
                toRows = capture(toRows),
                readPage = any(),
            )
        } returns Unit
    }

    private fun tokenSent(mint: String) = SolanaModelFixtures.transaction(
        accounts = listOf(
            SolanaModelFixtures.account(0, WALLET, pre = "1", post = "0.999995", isSigner = true),
            SolanaModelFixtures.account(1, WALLET_USDC, pre = RENT, post = RENT),
        ),
        instructions = emptyList(),
        pre = listOf(SolanaModelFixtures.tokenBalance(1, mint, WALLET, "10.000000")),
        post = listOf(SolanaModelFixtures.tokenBalance(1, mint, WALLET, "4.000000")),
    )

    private fun createLoader(from: Instant?, tokens: List<CryptoCurrency.Token>) = SolanaAddressLoader(
        provider = provider,
        address = WALLET,
        dumped = DumpFixtures.dumpedAddress(coin, tokens = tokens),
        userWalletId = USER_WALLET_ID,
        scope = detectorScope,
        from = from,
        repository = repository,
        blockpitCsvWriter = blockpitCsvWriter,
        retry = LoadRetry(maxRetries = MAX_RETRIES, baseDelayMillis = 1, jitterMillis = 0, random = Random.Default),
        txTypeDetectorFactory = txTypeDetectorFactory,
    )

    private fun token(mint: String, symbol: String) = DumpFixtures.token(
        network = network,
        contractAddress = mint,
        symbol = symbol,
        decimals = 6,
    )

    private fun tokenAccount(address: String) = SolanaAssociatedTokenAccount(
        address = address,
        mint = USDC_MINT,
        programId = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
    )

    private fun page(next: String?) = SolanaLoadedPage(transactions = emptyList(), nextPaginationToken = next)

    private companion object {
        const val MAX_RETRIES = 3
        const val WALLET = SolanaModelFixtures.WALLET
        const val WALLET_NAME = "My wallet"
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
        const val TOKEN_ACCOUNT = "9SHQTA66Ekh7ZgMnKWsjxXk6DwXku8przs45E8bcEe38"
        const val OTHER_TOKEN_ACCOUNT = "12gn9xgCGuMG26QvgJszBefbnrQ3Q3LYix2TurHn1qDu"
        const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        const val JITOSOL_MINT = "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn"
    }
}