package com.tangem.data.txhistory.csv

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.address.Address
import com.tangem.blockchain.transactionhistory.blockchains.blockbook.BlockBookAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.etherscan.EtherscanAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressHistoryProvider
import androidx.datastore.preferences.core.emptyPreferences
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.data.txhistory.blockbook.repository.DefaultBlockBookHistoryRepository
import com.tangem.data.txhistory.csv.analytics.CsvExportAnalyticsSender
import com.tangem.data.txhistory.dump.DefaultTxHistoryDumpRepository
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.etherscan.repository.DefaultEtherscanHistoryRepository
import com.tangem.data.txhistory.solana.repository.DefaultSolanaHistoryRepository
import com.tangem.data.txhistory.xrp.repository.DefaultXrpHistoryRepository
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.MultiAccountListSupplier
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.models.CsvExportSource
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.DumpedNetwork
import com.tangem.domain.txhistory.models.TxHistoryDump
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.CoroutineContext
import java.time.OffsetDateTime

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultCsvHistoryLoadManagerTest {

    private val multiAccountListSupplier: MultiAccountListSupplier = mockk()
    private val dumpRepository: DefaultTxHistoryDumpRepository = mockk()
    private val etherscanHistoryRepository: DefaultEtherscanHistoryRepository = mockk()
    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val loaderFactory: EtherscanAddressLoader.Factory = mockk()
    private val blockBookHistoryRepository: DefaultBlockBookHistoryRepository = mockk()
    private val blockBookLoaderFactory: BlockBookAddressLoader.Factory = mockk()
    private val blockBookProvider: BlockBookAddressHistoryProvider = mockk()
    private val bitcoinLoader: BlockBookAddressLoader = mockk()
    private val solanaHistoryRepository: DefaultSolanaHistoryRepository = mockk()
    private val solanaLoaderFactory: SolanaAddressLoader.Factory = mockk()
    private val solanaProvider: SolanaAddressHistoryProvider = mockk()
    private val solanaLoader: SolanaAddressLoader = mockk()
    private val xrpHistoryRepository: DefaultXrpHistoryRepository = mockk()
    private val xrpLoaderFactory: XrpAddressLoader.Factory = mockk()
    private val xrpProvider: XrpAddressHistoryProvider = mockk()
    private val xrpLoader: XrpAddressLoader = mockk()
    private val reportStore: CsvHistoryReportStore = mockk()
    private lateinit var stateStore: CsvHistoryStateStore
    private val txHistoryFeatureToggles: TxHistoryFeatureToggles = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val currentTimeProvider: CurrentTimeProvider = mockk()
    private val analyticsSender: CsvExportAnalyticsSender = mockk(relaxed = true)
    private val provider: EtherscanAddressHistoryProvider = mockk()
    private val ethereumLoader: EtherscanAddressLoader = mockk()
    private val polygonLoader: EtherscanAddressLoader = mockk()

    private val userWalletId = DumpFixtures.userWallet.walletId
    private val walletName = DumpFixtures.userWallet.name
    private val reportFile = File.createTempFile("wallet_2026-09-21_08-30-57", ".csv").apply { deleteOnExit() }
    private val completedState = CsvHistoryLoadState.Completed(
        userWalletId = DumpFixtures.userWallet.walletId,
        file = reportFile,
        completedAtMillis = NOW_MILLIS,
    )
    private val lockedWallet = DumpFixtures.userWallet.copy(
        scanResponse = DumpFixtures.userWallet.scanResponse.copy(
            card = DumpFixtures.userWallet.scanResponse.card.copy(wallets = emptyList()),
        ),
    )
    private val accountList = MockAccounts.createAccountList(activeAccounts = 1, userWalletId = userWalletId)
    private val ethereum = DumpFixtures.dumpedAddress(DumpFixtures.coin(Blockchain.Ethereum))
    private val polygon = DumpFixtures.dumpedAddress(DumpFixtures.coin(Blockchain.Polygon))
    private val dump = TxHistoryDump(
        userWalletId = userWalletId,
        createdAtMillis = 1_790_025_057_000L,
        networks = listOf(
            DumpedNetwork(network = ethereum.coin.network, addresses = listOf(ethereum)),
            DumpedNetwork(network = polygon.coin.network, addresses = listOf(polygon)),
        ),
    )

    @BeforeEach
    fun setUp() {
        clearMocks(
            multiAccountListSupplier,
            dumpRepository,
            etherscanHistoryRepository,
            walletManagersFacade,
            loaderFactory,
            blockBookHistoryRepository,
            blockBookLoaderFactory,
            blockBookProvider,
            bitcoinLoader,
            solanaHistoryRepository,
            solanaLoaderFactory,
            solanaProvider,
            solanaLoader,
            xrpHistoryRepository,
            xrpLoaderFactory,
            xrpProvider,
            xrpLoader,
            reportStore,
            txHistoryFeatureToggles,
            getUserWalletUseCase,
            currentTimeProvider,
            analyticsSender,
            ethereumLoader,
            polygonLoader,
        )
        every { multiAccountListSupplier.invokeMap() } returns flowOf(linkedMapOf(userWalletId to accountList))
        coEvery { dumpRepository.getDump(userWalletId) } returns null
        coEvery { dumpRepository.takeDump(accountList) } returns dump
        coEvery { dumpRepository.clearDump(any()) } just Runs
        every { etherscanHistoryRepository.clearAll() } just Runs
        every { blockBookHistoryRepository.clearAll() } just Runs
        every { solanaHistoryRepository.clearAll() } just Runs
        every { xrpHistoryRepository.clearAll() } just Runs
        coEvery { walletManagersFacade.getBlockBookHistoryProvider(any(), any()) } returns null
        coEvery { walletManagersFacade.getSolanaHistoryProvider(any(), any()) } returns null
        coEvery { walletManagersFacade.getXrpHistoryProvider(any(), any()) } returns null
        every { getUserWalletUseCase(userWalletId) } returns Either.Right(DumpFixtures.userWallet)
        every { reportStore.create(walletName, dump.createdAtMillis) } returns reportFile
        every { reportStore.clear() } just Runs
        every { currentTimeProvider.nowMillis() } returns NOW_MILLIS
        stateStore = CsvHistoryStateStore(
            appPreferencesStore = createAppPreferencesStore(
                dispatchers = TestingCoroutineDispatcherProvider(),
                preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
            ),
            json = NetworkJsonFactory.create(),
        )
        every { txHistoryFeatureToggles.isCsvExportEnabled } returns true
        stubNetwork(ethereum, ETHEREUM_ADDRESS, ethereumLoader)
        stubNetwork(polygon, POLYGON_ADDRESS, polygonLoader)
        coEvery { ethereumLoader.load() } just Runs
        coEvery { polygonLoader.load() } just Runs
        coEvery { ethereumLoader.writeBlockpitCsv(any(), walletName) } just Runs
        coEvery { polygonLoader.writeBlockpitCsv(any(), walletName) } just Runs
    }

    @Test
    fun `GIVEN nothing started WHEN the manager is created THEN the state is not started`() = runTest {
        // Act
        val manager = createManager()

        // Assert
        assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.NotStarted)
    }

    @Nested
    inner class Start {

        @Test
        fun `GIVEN no dump WHEN start THEN a dump is taken, the addresses are loaded and written and it completes`() =
            runTest {
                // Arrange
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { dumpRepository.takeDump(accountList) }
                coVerifyOrder {
                    ethereumLoader.load()
                    polygonLoader.load()
                    reportStore.create(walletName, dump.createdAtMillis)
                    ethereumLoader.writeBlockpitCsv(reportFile, walletName)
                    polygonLoader.writeBlockpitCsv(reportFile, walletName)
                }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a loading that never returns WHEN start THEN it returns at once with the state in progress`() =
            runTest {
                // Arrange
                coEvery { ethereumLoader.load() } coAnswers { CompletableDeferred<Unit>().await() }
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                runCurrent()

                // Assert
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.InProgress(userWalletId))
            }

        @Test
        fun `GIVEN loaders that keep a coroutine in their scope WHEN the loading completes THEN a new start loads again`() =
            runTest {
                // Arrange
                every {
                    loaderFactory.create(
                        provider = provider,
                        address = ETHEREUM_ADDRESS,
                        dumped = ethereum,
                        from = PERIOD_START,
                        userWalletId = userWalletId,
                        scope = any(),
                    )
                } answers {
                    arg<CoroutineScope>(LOADER_SCOPE_ARGUMENT).launch { awaitCancellation() }
                    ethereumLoader
                }
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                assertThat(manager.state.first()).isEqualTo(completedState)
                coVerify(exactly = 2) { ethereumLoader.load() }
            }

        @Test
        fun `GIVEN a stored dump WHEN start THEN it is loaded and no new dump is taken`() = runTest {
            // Arrange
            coEvery { dumpRepository.getDump(userWalletId) } returns dump
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { dumpRepository.takeDump(any()) }
            coVerify(exactly = 1) { ethereumLoader.load() }
        }

        @Test
        fun `GIVEN a network of BlockBook WHEN start THEN it gets a BlockBook loader that loads and writes with the others`() =
            runTest {
                // Arrange
                stubBitcoinNetwork()
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { bitcoinLoader.load() }
                coVerifyOrder {
                    reportStore.create(walletName, dump.createdAtMillis)
                    ethereumLoader.writeBlockpitCsv(reportFile, walletName)
                    polygonLoader.writeBlockpitCsv(reportFile, walletName)
                    bitcoinLoader.writeBlockpitCsv(reportFile, walletName)
                }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN the network of Solana WHEN start THEN it gets a Solana loader that loads and writes with the others`() =
            runTest {
                // Arrange
                val solana = DumpFixtures.dumpedAddress(DumpFixtures.coin(Blockchain.Solana))
                val dumpWithSolana = dump.copy(
                    networks = dump.networks + DumpedNetwork(network = solana.coin.network, addresses = listOf(solana)),
                )
                coEvery { dumpRepository.takeDump(accountList) } returns dumpWithSolana
                coEvery { walletManagersFacade.getEtherscanHistoryProvider(userWalletId, solana.coin.network) } returns
                    null
                coEvery { walletManagersFacade.getSolanaHistoryProvider(userWalletId, solana.coin.network) } returns
                    solanaProvider
                coEvery { walletManagersFacade.getAddresses(userWalletId, solana.coin.network) } returns
                    setOf(Address(SOLANA_ADDRESS))
                every {
                    solanaLoaderFactory.create(
                        provider = solanaProvider,
                        address = SOLANA_ADDRESS,
                        dumped = solana,
                        from = PERIOD_START,
                        userWalletId = userWalletId,
                        scope = any(),
                    )
                } returns solanaLoader
                coEvery { solanaLoader.load() } just Runs
                coEvery { solanaLoader.writeBlockpitCsv(any(), walletName) } just Runs
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { solanaLoader.load() }
                coVerifyOrder {
                    reportStore.create(walletName, dump.createdAtMillis)
                    ethereumLoader.writeBlockpitCsv(reportFile, walletName)
                    polygonLoader.writeBlockpitCsv(reportFile, walletName)
                    solanaLoader.writeBlockpitCsv(reportFile, walletName)
                }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN the network of XRP WHEN start THEN it gets an XRP loader that loads and writes with the others`() =
            runTest {
                // Arrange
                val xrp = DumpFixtures.dumpedAddress(DumpFixtures.coin(Blockchain.XRP))
                val dumpWithXrp = dump.copy(
                    networks = dump.networks + DumpedNetwork(network = xrp.coin.network, addresses = listOf(xrp)),
                )
                coEvery { dumpRepository.takeDump(accountList) } returns dumpWithXrp
                coEvery { walletManagersFacade.getEtherscanHistoryProvider(userWalletId, xrp.coin.network) } returns null
                coEvery { walletManagersFacade.getXrpHistoryProvider(userWalletId, xrp.coin.network) } returns xrpProvider
                coEvery { walletManagersFacade.getAddresses(userWalletId, xrp.coin.network) } returns
                    setOf(Address(XRP_ADDRESS))
                every {
                    xrpLoaderFactory.create(
                        provider = xrpProvider,
                        address = XRP_ADDRESS,
                        dumped = xrp,
                        from = PERIOD_START,
                        userWalletId = userWalletId,
                        scope = any(),
                    )
                } returns xrpLoader
                coEvery { xrpLoader.load() } just Runs
                coEvery { xrpLoader.writeBlockpitCsv(any(), walletName) } just Runs
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { xrpLoader.load() }
                coVerifyOrder {
                    reportStore.create(walletName, dump.createdAtMillis)
                    ethereumLoader.writeBlockpitCsv(reportFile, walletName)
                    polygonLoader.writeBlockpitCsv(reportFile, walletName)
                    xrpLoader.writeBlockpitCsv(reportFile, walletName)
                }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a network that is not Etherscan WHEN start THEN it gets no loader`() = runTest {
            // Arrange
            coEvery { walletManagersFacade.getEtherscanHistoryProvider(userWalletId, polygon.coin.network) } returns
                null
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { ethereumLoader.load() }
            coVerify(exactly = 0) { polygonLoader.load() }
        }

        @Test
        fun `GIVEN no network a provider serves WHEN start THEN it completes with the empty report`() = runTest {
            // Arrange
            coEvery { walletManagersFacade.getEtherscanHistoryProvider(any(), any()) } returns null
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { reportStore.create(walletName, dump.createdAtMillis) }
            assertThat(manager.state.first()).isEqualTo(completedState)
        }

        @Test
        fun `GIVEN a locked wallet without a wallet manager WHEN start THEN the loading fails and no report is made`() =
            runTest {
                // Arrange
                coEvery { walletManagersFacade.getEtherscanHistoryProvider(any(), any()) } returns null
                coEvery { walletManagersFacade.getAddresses(any(), any()) } returns emptySet()
                every { getUserWalletUseCase(userWalletId) } returns Either.Right(lockedWallet)
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.Failed(userWalletId))
                verify(exactly = 0) { reportStore.create(any(), any()) }
            }

        @Test
        fun `GIVEN a locked wallet with a wallet manager and no network a provider serves WHEN start THEN it completes`() =
            runTest {
                // Arrange
                coEvery { walletManagersFacade.getEtherscanHistoryProvider(any(), any()) } returns null
                every { getUserWalletUseCase(userWalletId) } returns Either.Right(lockedWallet)
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a stored dump and no account list of the wallet WHEN start THEN it loads without the accounts`() =
            runTest {
                // Arrange
                coEvery { dumpRepository.getDump(userWalletId) } returns dump
                every { multiAccountListSupplier.invokeMap() } returns flowOf(linkedMapOf<UserWalletId, AccountList>())
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                assertThat(manager.state.first()).isEqualTo(completedState)
                coVerify(exactly = 0) { dumpRepository.takeDump(any()) }
            }

        @Test
        fun `GIVEN a wallet that cannot be found WHEN start THEN the report is named with an empty wallet name`() =
            runTest {
                // Arrange
                every { getUserWalletUseCase(userWalletId) } returns Either.Left(GetUserWalletError.UserWalletNotFound)
                every { reportStore.create("", dump.createdAtMillis) } returns reportFile
                coEvery { ethereumLoader.writeBlockpitCsv(any(), "") } just Runs
                coEvery { polygonLoader.writeBlockpitCsv(any(), "") } just Runs
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a loading that is running WHEN start again THEN it returns at once and loads nothing twice`() =
            runTest {
                // Arrange
                val gate = CompletableDeferred<Unit>()
                coEvery { ethereumLoader.load() } coAnswers { gate.await() }
                val manager = createManager()
                manager.start(userWalletId, CsvExportSource.Upload)
                runCurrent()
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.InProgress(userWalletId))

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)

                // Assert
                coVerify(exactly = 1) { dumpRepository.takeDump(accountList) }
                coVerify(exactly = 1) { ethereumLoader.load() }
                gate.complete(Unit)
                advanceUntilIdle()
                assertThat(manager.state.first()).isEqualTo(completedState)
            }
    }

    @Nested
    inner class Queues {

        @Test
        fun `GIVEN loaders of two kinds WHEN start THEN the kinds run side by side and one kind one after another`() =
            runTest {
                // Arrange
                stubBitcoinNetwork()
                val ranAt = mutableMapOf<String, LongRange>()
                coEvery { ethereumLoader.load() } coAnswers { loadFor(ranAt, ETHEREUM_ADDRESS, 1_000L) }
                coEvery { polygonLoader.load() } coAnswers { loadFor(ranAt, POLYGON_ADDRESS, 1_000L) }
                coEvery { bitcoinLoader.load() } coAnswers { loadFor(ranAt, BITCOIN_ADDRESS, 1_500L) }
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceTimeBy(10_000L)

                // Assert
                assertThat(ranAt).isEqualTo(
                    mapOf(
                        ETHEREUM_ADDRESS to 0L..1_000L,
                        POLYGON_ADDRESS to 1_000L..2_000L,
                        BITCOIN_ADDRESS to 0L..1_500L,
                    ),
                )
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a loader that gives up WHEN start THEN it is skipped and the others are written and it completes`() =
            runTest {
                // Arrange
                stubBitcoinNetwork()
                coEvery { ethereumLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { polygonLoader.load() }
                coVerify(exactly = 0) { ethereumLoader.writeBlockpitCsv(any(), any()) }
                coVerifyOrder {
                    polygonLoader.writeBlockpitCsv(reportFile, walletName)
                    bitcoinLoader.writeBlockpitCsv(reportFile, walletName)
                }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a loader that fails to write WHEN start THEN the others are written and it completes`() = runTest {
            // Arrange
            coEvery { polygonLoader.writeBlockpitCsv(reportFile, walletName) } throws IOException("disk full")
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { ethereumLoader.writeBlockpitCsv(reportFile, walletName) }
            assertThat(manager.state.first()).isEqualTo(completedState)
        }

        @Test
        fun `GIVEN every loader gives up WHEN start THEN the loading fails with no report and the failure stored`() =
            runTest {
                // Arrange
                coEvery { ethereumLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                coEvery { polygonLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) { reportStore.create(any(), any()) }
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.Failed(userWalletId))
            }

        @Test
        fun `GIVEN the loading throws WHEN start THEN the failure is stored`() = runTest {
            // Arrange
            coEvery { dumpRepository.takeDump(accountList) } throws IllegalStateException("no accounts")
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.Failed(userWalletId))
        }

        @Test
        fun `GIVEN every loader fails to write WHEN start THEN the loading fails`() = runTest {
            // Arrange
            coEvery { ethereumLoader.writeBlockpitCsv(reportFile, walletName) } throws IOException("disk full")
            coEvery { polygonLoader.writeBlockpitCsv(reportFile, walletName) } throws IOException("disk full")
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.Failed(userWalletId))
        }

        @Test
        fun `GIVEN the report cannot be created WHEN start THEN it fails and the next start completes`() = runTest {
            // Arrange
            every { reportStore.create(any(), any()) } throws IOException("disk full") andThen reportFile
            coEvery { dumpRepository.getDump(userWalletId) } returnsMany listOf(null, dump)
            val manager = createManager()
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()
            assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.Failed(userWalletId))

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            assertThat(manager.state.first()).isEqualTo(completedState)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StoredState {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a stored state WHEN the manager is created THEN its state emits it at once`(model: StoredStateModel) =
            runTest {
                // Arrange
                stateStore.save(model.stored)

                // Act
                val manager = createManager()

                // Assert
                assertThat(manager.state.first()).isEqualTo(model.stored)
            }

        @Test
        fun `GIVEN a stored loading in progress WHEN start THEN it is not blocked and loads`() = runTest {
            // Arrange
            stateStore.save(CsvHistoryLoadState.InProgress(userWalletId))
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { ethereumLoader.load() }
            assertThat(manager.state.first()).isEqualTo(completedState)
        }

        private fun provideTestModels() = listOf(
            StoredStateModel(stored = completedState),
            StoredStateModel(stored = CsvHistoryLoadState.Failed(userWalletId)),
            StoredStateModel(stored = CsvHistoryLoadState.InProgress(userWalletId)),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Progress {

        @Test
        fun `GIVEN nothing stored WHEN start THEN in progress is stored before the load and nothing is cleared`() =
            runTest {
                // Arrange
                val stateAtLoad = mutableListOf<CsvHistoryLoadState>()
                coEvery { ethereumLoader.load() } coAnswers { stateAtLoad += stateStore.get() }
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                assertThat(stateAtLoad).containsExactly(CsvHistoryLoadState.InProgress(userWalletId))
                coVerify(exactly = 0) { dumpRepository.clearDump(any()) }
                verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
                verify(exactly = 0) { reportStore.clear() }
                assertThat(stateStore.get()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a loading that completed WHEN start THEN its dump, tables and report are cleared and it loads anew`() =
            runTest {
                // Arrange
                val manager = createManager()
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()
                verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
                verify(exactly = 0) { reportStore.clear() }

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { dumpRepository.clearDump(userWalletId) }
                verify(exactly = 1) { etherscanHistoryRepository.clearAll() }
                verify(exactly = 1) { blockBookHistoryRepository.clearAll() }
                verify(exactly = 1) { solanaHistoryRepository.clearAll() }
                verify(exactly = 1) { xrpHistoryRepository.clearAll() }
                verify(exactly = 1) { reportStore.clear() }
                coVerify(exactly = 2) { dumpRepository.takeDump(accountList) }
                coVerify(exactly = 2) { ethereumLoader.load() }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN a stored completed export WHEN start THEN everything is cleared before the new load`() = runTest {
            // Arrange
            stateStore.save(completedState)
            val stateAtLoad = mutableListOf<CsvHistoryLoadState>()
            coEvery { ethereumLoader.load() } coAnswers { stateAtLoad += stateStore.get() }
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { dumpRepository.clearDump(userWalletId) }
            verify(exactly = 1) { etherscanHistoryRepository.clearAll() }
            verify(exactly = 1) { blockBookHistoryRepository.clearAll() }
            verify(exactly = 1) { solanaHistoryRepository.clearAll() }
            verify(exactly = 1) { xrpHistoryRepository.clearAll() }
            coVerifyOrder {
                dumpRepository.clearDump(userWalletId)
                reportStore.clear()
                dumpRepository.takeDump(accountList)
                ethereumLoader.load()
            }
            assertThat(stateAtLoad).containsExactly(CsvHistoryLoadState.InProgress(userWalletId))
            assertThat(manager.state.first()).isEqualTo(completedState)
        }

        @Test
        fun `GIVEN a loading of the same wallet that failed WHEN start again THEN the stored dump is loaded and nothing cleared`() =
            runTest {
                // Arrange
                coEvery { ethereumLoader.load() } throws IllegalStateException("rate limit") andThen Unit
                coEvery { polygonLoader.load() } throws IllegalStateException("rate limit") andThen Unit
                coEvery { dumpRepository.getDump(userWalletId) } returnsMany listOf(null, dump)
                val manager = createManager()
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.Failed(userWalletId))

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { dumpRepository.takeDump(accountList) }
                coVerify(exactly = 0) { dumpRepository.clearDump(any()) }
                verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
                verify(exactly = 0) { reportStore.clear() }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an unfinished loading of another wallet stored WHEN start THEN both dumps and the stored data are cleared`(
            model: StoredStateModel,
        ) = runTest {
            // Arrange
            stateStore.save(model.stored)
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { dumpRepository.clearDump(OTHER_WALLET_ID) }
            coVerify(exactly = 1) { dumpRepository.clearDump(userWalletId) }
            verify(exactly = 1) { etherscanHistoryRepository.clearAll() }
            verify(exactly = 1) { blockBookHistoryRepository.clearAll() }
            verify(exactly = 1) { solanaHistoryRepository.clearAll() }
            verify(exactly = 1) { xrpHistoryRepository.clearAll() }
            verify(exactly = 1) { reportStore.clear() }
            coVerifyOrder {
                reportStore.clear()
                ethereumLoader.load()
            }
            assertThat(manager.state.first()).isEqualTo(completedState)
        }

        @Test
        fun `GIVEN an unfinished loading of the same wallet stored WHEN start THEN nothing is cleared`() = runTest {
            // Arrange
            stateStore.save(CsvHistoryLoadState.InProgress(userWalletId))
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { dumpRepository.clearDump(any()) }
            verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
            verify(exactly = 0) { reportStore.clear() }
            coVerify(exactly = 1) { ethereumLoader.load() }
            assertThat(manager.state.first()).isEqualTo(completedState)
        }

        @Test
        fun `GIVEN a failed loading of the same wallet stored WHEN start THEN nothing is cleared`() = runTest {
            // Arrange
            stateStore.save(CsvHistoryLoadState.Failed(userWalletId))
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { dumpRepository.clearDump(any()) }
            verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
            verify(exactly = 0) { reportStore.clear() }
            coVerify(exactly = 1) { ethereumLoader.load() }
            assertThat(manager.state.first()).isEqualTo(completedState)
        }

        private fun provideTestModels() = listOf(
            StoredStateModel(stored = CsvHistoryLoadState.InProgress(OTHER_WALLET_ID)),
            StoredStateModel(stored = CsvHistoryLoadState.Failed(OTHER_WALLET_ID)),
        )
    }

    @Nested
    inner class Foreground {

        @Test
        fun `GIVEN a loading WHEN the app goes to the background and comes back THEN it is cancelled and then completes`() =
            runTest {
                // Arrange
                val isForeground = MutableStateFlow(true)
                coEvery { ethereumLoader.load() } coAnswers { CompletableDeferred<Unit>().await() } andThen Unit
                coEvery { dumpRepository.getDump(userWalletId) } returnsMany listOf(null, dump)
                val manager = createManager(isForeground = isForeground)
                manager.start(userWalletId, CsvExportSource.Upload)
                runCurrent()

                // Act
                isForeground.value = false
                advanceUntilIdle()
                val inBackground = manager.state.first()
                isForeground.value = true
                advanceUntilIdle()

                // Assert
                assertThat(inBackground).isEqualTo(CsvHistoryLoadState.InProgress(userWalletId))
                coVerify(exactly = 2) { ethereumLoader.load() }
                coVerify(exactly = 1) { dumpRepository.takeDump(accountList) }
                verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN the app in the background WHEN start THEN it is in progress at once and loads when it comes back`() =
            runTest {
                // Arrange
                val isForeground = MutableStateFlow(false)
                val manager = createManager(isForeground = isForeground)

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()
                val inBackground = manager.state.first()
                coVerify(exactly = 0) { ethereumLoader.load() }
                isForeground.value = true
                advanceUntilIdle()

                // Assert
                assertThat(inBackground).isEqualTo(CsvHistoryLoadState.InProgress(userWalletId))
                coVerify(exactly = 1) { ethereumLoader.load() }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ResumeIfInterrupted {

        @Test
        fun `GIVEN a stored loading in progress WHEN resumeIfInterrupted THEN it is not blocked and completes`() =
            runTest {
                // Arrange
                stateStore.save(CsvHistoryLoadState.InProgress(userWalletId))
                val manager = createManager()

                // Act
                manager.resumeIfInterrupted()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { ethereumLoader.load() }
                verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        @Test
        fun `GIVEN nothing stored WHEN resumeIfInterrupted THEN nothing is loaded`() = runTest {
            // Arrange
            val manager = createManager()

            // Act
            manager.resumeIfInterrupted()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { dumpRepository.takeDump(any()) }
            assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.NotStarted)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a finished export stored WHEN resumeIfInterrupted THEN nothing is loaded and the state stays`(
            model: StoredStateModel,
        ) = runTest {
            // Arrange
            stateStore.save(model.stored)
            val manager = createManager()

            // Act
            manager.resumeIfInterrupted()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { dumpRepository.takeDump(any()) }
            coVerify(exactly = 0) { ethereumLoader.load() }
            assertThat(manager.state.first()).isEqualTo(model.stored)
        }

        @Test
        fun `GIVEN the export toggle off WHEN resumeIfInterrupted THEN nothing is loaded and the state stays`() =
            runTest {
                // Arrange
                every { txHistoryFeatureToggles.isCsvExportEnabled } returns false
                stateStore.save(CsvHistoryLoadState.InProgress(userWalletId))
                val manager = createManager()

                // Act
                manager.resumeIfInterrupted()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { ethereumLoader.load() }
                verify(exactly = 0) { getUserWalletUseCase(any()) }
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.InProgress(userWalletId))
            }

        @Test
        fun `GIVEN a stored wallet that is gone WHEN resumeIfInterrupted THEN the store is cleared and the state is not started`() =
            runTest {
                // Arrange
                stateStore.save(CsvHistoryLoadState.InProgress(userWalletId))
                every { getUserWalletUseCase(userWalletId) } returns Either.Left(GetUserWalletError.UserWalletNotFound)
                val manager = createManager()

                // Act
                manager.resumeIfInterrupted()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { ethereumLoader.load() }
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.NotStarted)
            }

        private fun provideTestModels() = listOf(
            StoredStateModel(stored = completedState),
            StoredStateModel(stored = CsvHistoryLoadState.Failed(userWalletId)),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnWalletsDeleted {

        @Test
        fun `GIVEN the loading of a wallet running WHEN it is deleted THEN the loading stops and its data is cleared`() =
            runTest {
                // Arrange
                coEvery { ethereumLoader.load() } coAnswers { CompletableDeferred<Unit>().await() }
                val manager = createManager()
                manager.start(userWalletId, CsvExportSource.Upload)
                runCurrent()

                // Act
                manager.onWalletsDeleted(listOf(userWalletId))
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 0) { polygonLoader.load() }
                coVerify(exactly = 1) { dumpRepository.clearDump(userWalletId) }
                verify(exactly = 1) { etherscanHistoryRepository.clearAll() }
                verify(exactly = 1) { blockBookHistoryRepository.clearAll() }
                verify(exactly = 1) { solanaHistoryRepository.clearAll() }
                verify(exactly = 1) { xrpHistoryRepository.clearAll() }
                verify(exactly = 1) { reportStore.clear() }
                assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.NotStarted)
            }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a stored export of a wallet WHEN the wallet is deleted THEN the export is cleared`(
            model: StoredStateModel,
        ) = runTest {
            // Arrange
            stateStore.save(model.stored)
            val manager = createManager()

            // Act
            manager.onWalletsDeleted(listOf(userWalletId))

            // Assert
            coVerify(exactly = 1) { dumpRepository.clearDump(userWalletId) }
            verify(exactly = 1) { etherscanHistoryRepository.clearAll() }
            verify(exactly = 1) { blockBookHistoryRepository.clearAll() }
            verify(exactly = 1) { solanaHistoryRepository.clearAll() }
            verify(exactly = 1) { xrpHistoryRepository.clearAll() }
            verify(exactly = 1) { reportStore.clear() }
            assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.NotStarted)
        }

        @Test
        fun `GIVEN nothing stored WHEN a wallet is deleted THEN only its dump is cleared`() = runTest {
            // Arrange
            val manager = createManager()

            // Act
            manager.onWalletsDeleted(listOf(userWalletId))

            // Assert
            coVerify(exactly = 1) { dumpRepository.clearDump(userWalletId) }
            verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
            verify(exactly = 0) { reportStore.clear() }
            assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.NotStarted)
        }

        @Test
        fun `GIVEN the export of another wallet WHEN a wallet is deleted THEN only the dump of the deleted one is cleared`() =
            runTest {
                // Arrange
                val manager = createManager()
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Act
                manager.onWalletsDeleted(listOf(OTHER_WALLET_ID))

                // Assert
                coVerify(exactly = 1) { dumpRepository.clearDump(OTHER_WALLET_ID) }
                coVerify(exactly = 0) { dumpRepository.clearDump(userWalletId) }
                verify(exactly = 0) { etherscanHistoryRepository.clearAll() }
                verify(exactly = 0) { reportStore.clear() }
                assertThat(manager.state.first()).isEqualTo(completedState)
            }

        private fun provideTestModels() = listOf(
            StoredStateModel(stored = completedState),
            StoredStateModel(stored = CsvHistoryLoadState.Failed(userWalletId)),
            StoredStateModel(stored = CsvHistoryLoadState.InProgress(userWalletId)),
        )
    }

    @Nested
    inner class Analytics {

        private val ethereumId = ethereum.coin.network.rawId
        private val polygonId = polygon.coin.network.rawId
        private val bitcoinId = DumpFixtures.coin(Blockchain.Bitcoin).network.rawId

        @Test
        fun `GIVEN a start by the upload button WHEN the networks are known THEN the button is sent once with their count`() =
            runTest {
                // Arrange
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { analyticsSender.sendButtonTapped(CsvExportSource.Upload, networksCount = 2) }
                verify(exactly = 1) { analyticsSender.sendButtonTapped(any(), any()) }
            }

        @Test
        fun `GIVEN a start by export again with a BlockBook network WHEN start THEN the button counts it too`() =
            runTest {
                // Arrange
                stubBitcoinNetwork()
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.ExportAgain)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { analyticsSender.sendButtonTapped(CsvExportSource.ExportAgain, networksCount = 3) }
            }

        @Test
        fun `GIVEN a network no provider serves WHEN start THEN it is not counted`() = runTest {
            // Arrange
            val dogecoin = DumpFixtures.dumpedAddress(DumpFixtures.coin(Blockchain.Dogecoin))
            coEvery { dumpRepository.takeDump(accountList) } returns dump.copy(
                networks = dump.networks + DumpedNetwork(network = dogecoin.coin.network, addresses = listOf(dogecoin)),
            )
            coEvery { walletManagersFacade.getEtherscanHistoryProvider(userWalletId, dogecoin.coin.network) } returns null
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsSender.sendButtonTapped(CsvExportSource.Upload, networksCount = 2) }
        }

        @Test
        fun `GIVEN the same blockchain in two accounts WHEN start THEN it is counted once`() = runTest {
            // Arrange
            val derivation = Network.DerivationPath.Custom("m/44'/60'/1'/0/0")
            val secondEthereum = DumpFixtures.dumpedAddress(DumpFixtures.coin(Blockchain.Ethereum, derivation))
            coEvery { dumpRepository.takeDump(accountList) } returns dump.copy(
                networks = dump.networks + DumpedNetwork(
                    network = secondEthereum.coin.network,
                    addresses = listOf(secondEthereum),
                ),
            )
            stubNetwork(secondEthereum, ETHEREUM_ADDRESS, ethereumLoader)
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsSender.sendButtonTapped(CsvExportSource.Upload, networksCount = 2) }
        }

        @Test
        fun `GIVEN a loading running WHEN start again THEN the button is not sent twice`() = runTest {
            // Arrange
            coEvery { ethereumLoader.load() } coAnswers { CompletableDeferred<Unit>().await() }
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            runCurrent()
            manager.start(userWalletId, CsvExportSource.ExportAgain)
            runCurrent()

            // Assert
            verify(exactly = 1) { analyticsSender.sendButtonTapped(any(), any()) }
        }

        @Test
        fun `GIVEN a loading interrupted with the app killed WHEN resumeIfInterrupted THEN no button is sent`() =
            runTest {
                // Arrange
                stateStore.save(CsvHistoryLoadState.InProgress(userWalletId, CsvExportSource.ExportAgain))
                val manager = createManager()

                // Act
                manager.resumeIfInterrupted()
                advanceUntilIdle()

                // Assert
                verify(exactly = 0) { analyticsSender.sendButtonTapped(any(), any()) }
            }

        @Test
        fun `GIVEN every loader loaded WHEN the loading completes THEN a success is sent with the seconds since the dump`() =
            runTest {
                // Arrange
                every { currentTimeProvider.nowMillis() } returns dump.createdAtMillis + SECONDS_90_AND_A_HALF
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsSender.sendFinished(
                        source = CsvExportSource.Upload,
                        networksCount = 2,
                        failedNetworks = emptyList(),
                        failedProviders = emptyList(),
                        durationSeconds = 90,
                    )
                }
                verify(exactly = 0) { analyticsSender.sendFailed(any(), any()) }
            }

        @Test
        fun `GIVEN a loader gave up WHEN the loading completes THEN the finish names its network and provider`() =
            runTest {
                // Arrange
                coEvery { ethereumLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.ExportAgain)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsSender.sendFinished(
                        source = CsvExportSource.ExportAgain,
                        networksCount = 2,
                        failedNetworks = listOf(ethereumId),
                        failedProviders = listOf("Etherscan"),
                        durationSeconds = any(),
                    )
                }
            }

        @Test
        fun `GIVEN a loader failed to write WHEN the loading completes THEN the finish names its network`() = runTest {
            // Arrange
            coEvery { polygonLoader.writeBlockpitCsv(reportFile, walletName) } throws IOException("disk full")
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsSender.sendFinished(
                    source = CsvExportSource.Upload,
                    networksCount = 2,
                    failedNetworks = listOf(polygonId),
                    failedProviders = listOf("Etherscan"),
                    durationSeconds = any(),
                )
            }
        }

        @Test
        fun `GIVEN loaders of two providers gave up WHEN the loading completes THEN both providers are named`() =
            runTest {
                // Arrange
                stubBitcoinNetwork()
                coEvery { ethereumLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                coEvery { bitcoinLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsSender.sendFinished(
                        source = CsvExportSource.Upload,
                        networksCount = 3,
                        failedNetworks = listOf(ethereumId, bitcoinId),
                        failedProviders = listOf("Etherscan", "BlockBook"),
                        durationSeconds = any(),
                    )
                }
            }

        @Test
        fun `GIVEN two networks of one provider gave up WHEN the loading completes THEN the provider is named once`() =
            runTest {
                // Arrange
                stubBitcoinNetwork()
                coEvery { ethereumLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                coEvery { polygonLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
                val manager = createManager()

                // Act
                manager.start(userWalletId, CsvExportSource.Upload)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsSender.sendFinished(
                        source = CsvExportSource.Upload,
                        networksCount = 3,
                        failedNetworks = listOf(ethereumId, polygonId),
                        failedProviders = listOf("Etherscan"),
                        durationSeconds = any(),
                    )
                }
            }

        @Test
        fun `GIVEN every loader gives up WHEN the loading fails THEN a failure is sent and no finish`() = runTest {
            // Arrange
            every { currentTimeProvider.nowMillis() } returns dump.createdAtMillis + SECONDS_90_AND_A_HALF
            coEvery { ethereumLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
            coEvery { polygonLoader.load() } throws LoadGaveUpException("a page", IllegalStateException("429"))
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.ExportAgain)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsSender.sendFailed(CsvExportSource.ExportAgain, durationSeconds = 90) }
            verify(exactly = 0) { analyticsSender.sendFinished(any(), any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN the dump cannot be taken WHEN start THEN a failure is sent and no button`() = runTest {
            // Arrange
            coEvery { dumpRepository.takeDump(accountList) } throws IOException("no dump")
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsSender.sendFailed(CsvExportSource.Upload, durationSeconds = 0) }
            verify(exactly = 0) { analyticsSender.sendButtonTapped(any(), any()) }
            assertThat(manager.state.first()).isEqualTo(CsvHistoryLoadState.Failed(userWalletId))
        }

        @Test
        fun `GIVEN a loading started by export again WHEN the app is killed and resumed THEN the finish keeps the source`() =
            runTest {
                // Arrange
                stateStore.save(CsvHistoryLoadState.InProgress(userWalletId, CsvExportSource.ExportAgain))
                val manager = createManager()

                // Act
                manager.resumeIfInterrupted()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsSender.sendFinished(
                        source = CsvExportSource.ExportAgain,
                        networksCount = 2,
                        failedNetworks = emptyList(),
                        failedProviders = emptyList(),
                        durationSeconds = any(),
                    )
                }
            }

        @Test
        fun `GIVEN a start WHEN the loading is prepared THEN the state keeps the source of the button`() = runTest {
            // Arrange
            coEvery { ethereumLoader.load() } coAnswers { CompletableDeferred<Unit>().await() }
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.ExportAgain)
            runCurrent()

            // Assert
            assertThat(manager.state.first())
                .isEqualTo(CsvHistoryLoadState.InProgress(userWalletId, CsvExportSource.ExportAgain))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PeriodStart {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the moment of the dump WHEN start THEN the loaders go back to the start of the previous year in UTC`(
            model: PeriodModel,
        ) = runTest {
            // Arrange
            val expectedStart = OffsetDateTime.parse(model.expectedStart).toInstant()
            val dumpedAtMillis = OffsetDateTime.parse(model.dumpedAt).toInstant().toEpochMilli()
            coEvery { dumpRepository.takeDump(accountList) } returns dump.copy(createdAtMillis = dumpedAtMillis)
            every { reportStore.create(walletName, dumpedAtMillis) } returns reportFile
            every {
                loaderFactory.create(
                    provider = provider,
                    address = ETHEREUM_ADDRESS,
                    dumped = ethereum,
                    from = expectedStart,
                    userWalletId = userWalletId,
                    scope = any(),
                )
            } returns ethereumLoader
            every {
                loaderFactory.create(
                    provider = provider,
                    address = POLYGON_ADDRESS,
                    dumped = polygon,
                    from = expectedStart,
                    userWalletId = userWalletId,
                    scope = any(),
                )
            } returns polygonLoader
            val manager = createManager()

            // Act
            manager.start(userWalletId, CsvExportSource.Upload)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                loaderFactory.create(
                    provider = provider,
                    address = ETHEREUM_ADDRESS,
                    dumped = ethereum,
                    from = expectedStart,
                    userWalletId = userWalletId,
                    scope = any(),
                )
            }
            verify(exactly = 1) {
                loaderFactory.create(
                    provider = provider,
                    address = POLYGON_ADDRESS,
                    dumped = polygon,
                    from = expectedStart,
                    userWalletId = userWalletId,
                    scope = any(),
                )
            }
        }

        private fun provideTestModels() = listOf(
            PeriodModel(dumpedAt = "2026-11-27T14:30:05Z", expectedStart = "2025-01-01T00:00:00Z"),
            PeriodModel(dumpedAt = "2026-01-01T00:00:00Z", expectedStart = "2025-01-01T00:00:00Z"),
            PeriodModel(dumpedAt = "2025-12-31T23:59:59Z", expectedStart = "2024-01-01T00:00:00Z"),
            PeriodModel(dumpedAt = "2026-01-01T02:00:00+03:00", expectedStart = "2024-01-01T00:00:00Z"),
            PeriodModel(dumpedAt = "2024-06-15T12:00:00Z", expectedStart = "2023-01-01T00:00:00Z"),
        )
    }

    data class PeriodModel(val dumpedAt: String, val expectedStart: String)

    data class StoredStateModel(val stored: CsvHistoryLoadState)

    private suspend fun TestScope.loadFor(ranAt: MutableMap<String, LongRange>, address: String, durationMillis: Long) {
        val startedAt = currentTime
        delay(durationMillis)
        ranAt[address] = startedAt..currentTime
    }

    private fun stubBitcoinNetwork() {
        val bitcoin = DumpFixtures.dumpedAddress(DumpFixtures.coin(Blockchain.Bitcoin))
        val dumpWithBitcoin = dump.copy(
            networks = dump.networks + DumpedNetwork(network = bitcoin.coin.network, addresses = listOf(bitcoin)),
        )
        coEvery { dumpRepository.takeDump(accountList) } returns dumpWithBitcoin
        coEvery { walletManagersFacade.getEtherscanHistoryProvider(userWalletId, bitcoin.coin.network) } returns null
        coEvery { walletManagersFacade.getBlockBookHistoryProvider(userWalletId, bitcoin.coin.network) } returns
            blockBookProvider
        coEvery { walletManagersFacade.getAddresses(userWalletId, bitcoin.coin.network) } returns
            setOf(Address(BITCOIN_ADDRESS))
        every {
            blockBookLoaderFactory.create(
                provider = blockBookProvider,
                address = BITCOIN_ADDRESS,
                dumped = bitcoin,
                from = PERIOD_START,
                userWalletId = userWalletId,
                scope = any(),
            )
        } returns bitcoinLoader
        coEvery { bitcoinLoader.load() } just Runs
        coEvery { bitcoinLoader.writeBlockpitCsv(any(), walletName) } just Runs
    }

    private fun TestScope.createManager(isForeground: MutableStateFlow<Boolean>? = null): DefaultCsvHistoryLoadManager {
        val context = backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)
        val appScope = if (isForeground == null) {
            TestAppCoroutineScope(context)
        } else {
            ForegroundAppScope(context, isForeground)
        }

        return createManager(appScope)
    }

    private fun createManager(appScope: AppCoroutineScope) = DefaultCsvHistoryLoadManager(
        appScope = appScope,
        multiAccountListSupplier = multiAccountListSupplier,
        dumpRepository = dumpRepository,
        etherscanHistoryRepository = etherscanHistoryRepository,
        walletManagersFacade = walletManagersFacade,
        loaderFactory = loaderFactory,
        blockBookHistoryRepository = blockBookHistoryRepository,
        blockBookLoaderFactory = blockBookLoaderFactory,
        solanaHistoryRepository = solanaHistoryRepository,
        solanaLoaderFactory = solanaLoaderFactory,
        xrpHistoryRepository = xrpHistoryRepository,
        xrpLoaderFactory = xrpLoaderFactory,
        reportStore = reportStore,
        stateStore = stateStore,
        getUserWalletUseCase = getUserWalletUseCase,
        txHistoryFeatureToggles = txHistoryFeatureToggles,
        currentTimeProvider = currentTimeProvider,
        analyticsSender = analyticsSender,
    )

    private fun stubNetwork(dumped: DumpedAddress, address: String, loader: EtherscanAddressLoader) {
        val network = dumped.coin.network

        coEvery { walletManagersFacade.getEtherscanHistoryProvider(userWalletId, network) } returns provider
        coEvery { walletManagersFacade.getAddresses(userWalletId, network) } returns setOf(Address(address))
        every {
            loaderFactory.create(
                provider = provider,
                address = address,
                dumped = dumped,
                from = PERIOD_START,
                userWalletId = userWalletId,
                scope = any(),
            )
        } returns loader
    }

    private companion object {
        const val ETHEREUM_ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val POLYGON_ADDRESS = "0x38630c8ec92494cf96ded12060d8136b75e7a8b5"
        const val BITCOIN_ADDRESS = "bc1q2h9dg7krrys54u53wrhnts4gncmv99dg4uqglw"
        const val SOLANA_ADDRESS = "FKvZwBTjikJVTKPvM1UzmA1GJwawWScLAMvC6XtNa7f5"
        const val XRP_ADDRESS = "rJi7H7dvvMJgWFAfGS1DvDXV631oAPr7Wp"
        const val LOADER_SCOPE_ARGUMENT = 5
        const val SECONDS_90_AND_A_HALF = 90_500L
        val OTHER_WALLET_ID = UserWalletId("fedcba9876543210")
        val NOW_MILLIS = Instant.parse("2026-11-27T14:30:05Z").toEpochMilli()
        val PERIOD_START: Instant = Instant.parse("2025-01-01T00:00:00Z")
    }

    private class ForegroundAppScope(
        override val coroutineContext: CoroutineContext,
        override val isForeground: MutableStateFlow<Boolean>,
    ) : AppCoroutineScope
}