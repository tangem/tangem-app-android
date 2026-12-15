package com.tangem.data.txhistory.csv

import com.tangem.blockchain.common.address.Address
import com.tangem.data.txhistory.blockbook.repository.DefaultBlockBookHistoryRepository
import com.tangem.data.txhistory.dump.DefaultTxHistoryDumpRepository
import com.tangem.data.txhistory.etherscan.repository.DefaultEtherscanHistoryRepository
import com.tangem.data.txhistory.solana.repository.DefaultSolanaHistoryRepository
import com.tangem.data.txhistory.xrp.repository.DefaultXrpHistoryRepository
import com.tangem.domain.account.supplier.MultiAccountListSupplier
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.csv.CsvHistoryLoadManager
import com.tangem.domain.txhistory.models.CsvHistoryLoadState
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.TxHistoryDump
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.replayOnForeground
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The loading belongs to the manager: it runs in the scope of the app, one at a time. It is prepared at once, and what
 * asks the network runs only while the app is on the screen. When the app goes to the background that part is
 * cancelled and the page that was in flight is dropped, and when the app comes back it starts again; the loaders skip
 * what is loaded already, so it goes on from the last stored page.
 *
 * The state of the export is the one kept in [CsvHistoryStateStore], nowhere else: the manager only writes it there, so
 * it survives the app. An interrupted loading goes on with [resumeIfInterrupted], a failed one shows its failure, a
 * completed one shows its report for as long as the file exists.
 *
 * The loaders are split by what serves the history: Etherscan, BlockBook, Solana's node, the XRP Ledger. The loaders of
 * one kind wait in one queue, one after another, as they ask one service; the queues of the kinds run side by side. A
 * loader that gave up is skipped: what the others loaded is in the report, and the addresses that failed are not. When
 * every loader failed there is nothing to report, and the loading fails. A locked wallet has no wallet manager, and a
 * network of it with no provider found fails the loading too: it cannot be told from a network no provider serves.
 */
@Suppress("LongParameterList")
@Singleton
internal class DefaultCsvHistoryLoadManager @Inject constructor(
    private val appScope: AppCoroutineScope,
    multiAccountListSupplier: MultiAccountListSupplier,
    private val dumpRepository: DefaultTxHistoryDumpRepository,
    private val etherscanHistoryRepository: DefaultEtherscanHistoryRepository,
    private val walletManagersFacade: WalletManagersFacade,
    private val loaderFactory: EtherscanAddressLoader.Factory,
    private val blockBookHistoryRepository: DefaultBlockBookHistoryRepository,
    private val blockBookLoaderFactory: BlockBookAddressLoader.Factory,
    private val solanaHistoryRepository: DefaultSolanaHistoryRepository,
    private val solanaLoaderFactory: SolanaAddressLoader.Factory,
    private val xrpHistoryRepository: DefaultXrpHistoryRepository,
    private val xrpLoaderFactory: XrpAddressLoader.Factory,
    private val reportStore: CsvHistoryReportStore,
    private val stateStore: CsvHistoryStateStore,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val txHistoryFeatureToggles: TxHistoryFeatureToggles,
    private val currentTimeProvider: CurrentTimeProvider,
) : CsvHistoryLoadManager {

    @Volatile
    private var loadingJob: Job? = null

    private val allAccounts = multiAccountListSupplier.invokeMap()
        .distinctUntilChanged()
        .shareIn(appScope, SharingStarted.Eagerly, 1)

    override val state: Flow<CsvHistoryLoadState> = stateStore.state

    private val CsvHistoryLoadState.userWalletIdOrNull: UserWalletId?
        get() = when (this) {
            CsvHistoryLoadState.NotStarted -> null
            is CsvHistoryLoadState.InProgress -> userWalletId
            is CsvHistoryLoadState.Failed -> userWalletId
            is CsvHistoryLoadState.Completed -> userWalletId
        }

    override fun start(userWalletId: UserWalletId) {
        launchLoading(userWalletId)
    }

    override fun resumeIfInterrupted() {
        if (!txHistoryFeatureToggles.isCsvExportEnabled) return

        appScope.launch {
            val interrupted = stateStore.get() as? CsvHistoryLoadState.InProgress ?: return@launch

            if (getUserWalletUseCase(interrupted.userWalletId).getOrNull() == null) {
                stateStore.clear()
            } else {
                launchLoading(interrupted.userWalletId)
            }
        }
    }

    /**
     * A deleted wallet takes its export with it. The loading of that wallet stops and what it loaded and wrote is
     * removed; the dump of every deleted wallet is removed either way.
     */
    suspend fun onWalletsDeleted(userWalletIds: List<UserWalletId>) {
        userWalletIds.forEach { dumpRepository.clearDump(it) }

        val loadedWalletId = stateStore.get().userWalletIdOrNull
        if (loadedWalletId == null || loadedWalletId !in userWalletIds) return

        loadingJob?.cancelAndJoin()
        loadingJob = null
        clearStored()
    }

    private fun launchLoading(userWalletId: UserWalletId) {
        if (loadingJob?.isActive == true) return

        loadingJob = appScope.launch {
            runSuspendCatching { prepare(userWalletId) }.onFailure { error ->
                TangemLogger.e("TxHistory CSV: the loading cannot be prepared", error)
                return@launch fail(userWalletId)
            }
            replayOnForeground(foreground = appScope.isForeground) {
                runSuspendCatching { load(userWalletId) }.onFailure { error ->
                    TangemLogger.e("TxHistory CSV: the loading failed", error)
                    fail(userWalletId)
                }
            }.join()
        }
    }

    /**
     * A loading that follows a completed one, or one of another wallet, begins anew: what the earlier one loaded and
     * wrote is cleared. One that follows a failed or an interrupted loading of the same wallet goes on.
     */
    private suspend fun prepare(userWalletId: UserWalletId) {
        val earlier = stateStore.get()
        val earlierWalletId = earlier.userWalletIdOrNull
        val isNewExport = earlier is CsvHistoryLoadState.Completed ||
            earlierWalletId != null && earlierWalletId != userWalletId

        if (isNewExport) {
            setOfNotNull(earlierWalletId, userWalletId).forEach { dumpRepository.clearDump(it) }
            clearStored()
        }
        stateStore.save(CsvHistoryLoadState.InProgress(userWalletId))
    }

    private suspend fun load(userWalletId: UserWalletId) {
        val dump = dumpRepository.getDump(userWalletId)
            ?: dumpRepository.takeDump(allAccounts.mapNotNull { it[userWalletId] }.first())
        val loadingContext = currentCoroutineContext()
        // A loader keeps a coroutine in its scope that never ends, so the scope is cancelled with the report: in the
        // scope of the loading itself the loading would never return and the next start would find it running
        val loadersScope = CoroutineScope(loadingContext + SupervisorJob(loadingContext.job))

        try {
            val loaders = createLoaders(
                userWalletId = userWalletId,
                dump = dump,
                from = periodStart(dump.createdAtMillis),
                scope = loadersScope,
            )
            val loaded = loaders - loadAll(loaders)
            val report = if (loaders.isNotEmpty() && loaded.isEmpty()) null else writeReport(userWalletId, dump, loaded)

            if (report == null) fail(userWalletId) else complete(userWalletId, report)
        } finally {
            loadersScope.cancel()
        }
    }

    /**
     * The queue of each kind runs in a coroutine of its own. A loader that gave up does not stop its queue: the next
     * one goes on.
     *
     * @return the loaders that gave up
     */
    private suspend fun loadAll(loaders: List<CsvAddressLoader>): Set<CsvAddressLoader> = coroutineScope {
        loaders.groupBy { loader -> loader::class }.values
            .map { queue -> async { queue.filterNot { loader -> loader.loadOrSkip() } } }
            .awaitAll()
            .flatten()
            .toSet()
    }

    private suspend fun CsvAddressLoader.loadOrSkip(): Boolean {
        return runSuspendCatching { load() }
            .onFailure { error ->
                TangemLogger.e("TxHistory CSV: a loader of ${this::class.simpleName} is skipped", error)
            }
            .isSuccess
    }

    /** @return the report, `null` when there were loaders and none of them could write to it */
    private suspend fun writeReport(
        userWalletId: UserWalletId,
        dump: TxHistoryDump,
        loaders: List<CsvAddressLoader>,
    ): File? {
        val walletName = getUserWalletUseCase(userWalletId).getOrNull()?.name.orEmpty()
        val report = reportStore.create(walletName = walletName, createdAtMillis = dump.createdAtMillis)
        val writtenCount = loaders.count { loader ->
            runSuspendCatching { loader.writeBlockpitCsv(report, walletName) }
                .onFailure { error ->
                    TangemLogger.e("TxHistory CSV: a loader of ${loader::class.simpleName} wrote nothing", error)
                }
                .isSuccess
        }

        return report.takeIf { loaders.isEmpty() || writtenCount > 0 }
    }

    private suspend fun complete(userWalletId: UserWalletId, report: File) {
        val completed = CsvHistoryLoadState.Completed(
            userWalletId = userWalletId,
            file = report,
            completedAtMillis = currentTimeProvider.nowMillis(),
        )

        stateStore.save(completed)
    }

    private suspend fun fail(userWalletId: UserWalletId) {
        val failed = CsvHistoryLoadState.Failed(userWalletId)

        stateStore.save(failed)
    }

    private suspend fun clearStored() {
        etherscanHistoryRepository.clearAll()
        blockBookHistoryRepository.clearAll()
        solanaHistoryRepository.clearAll()
        xrpHistoryRepository.clearAll()
        reportStore.clear()
        stateStore.clear()
    }

    /**
     * The history is loaded for the year the loading began in and the previous one: back to the first moment of the
     * previous year. The year is the UTC one, as the report is in UTC, and the explorer's timestamps are Unix time
     * with no zone. It comes from the moment of the dump, not from the present, so the period is the same for every
     * run of the same loading.
     */
    private fun periodStart(dumpedAtMillis: Long): Instant {
        val year = Instant.ofEpochMilli(dumpedAtMillis).atOffset(ZoneOffset.UTC).year

        return LocalDate.of(year - 1, Month.JANUARY, 1).atStartOfDay(ZoneOffset.UTC).toInstant()
    }

    private suspend fun createLoaders(
        userWalletId: UserWalletId,
        dump: TxHistoryDump,
        from: Instant,
        scope: CoroutineScope,
    ): List<CsvAddressLoader> {
        val isLocked = getUserWalletUseCase(userWalletId).getOrNull()?.isLocked == true

        return dump.networks.flatMap { dumpedNetwork ->
            val loaderFor = loaderFactoryOf(
                userWalletId = userWalletId,
                network = dumpedNetwork.network,
                from = from,
                scope = scope,
            )

            if (loaderFor == null) {
                // A locked wallet has no wallet manager, so its network looks like one that no provider serves
                val isManagerMissing = isLocked &&
                    walletManagersFacade.getAddresses(userWalletId, dumpedNetwork.network).isEmpty()

                check(!isManagerMissing) { "The wallet is locked, so its wallet manager cannot be built" }
                return@flatMap emptyList()
            }
            val addresses = walletManagersFacade.getAddresses(userWalletId, dumpedNetwork.network)
                .map(Address::value)

            dumpedNetwork.addresses.flatMap { dumped ->
                addresses.map { address -> loaderFor(address, dumped) }
            }
        }
    }

    /**
     * The history of a network comes from one provider: Etherscan when it has the network, else BlockBook, else
     * Solana's node, else the XRP Ledger's. `null` when none of them has it.
     */
    private suspend fun loaderFactoryOf(
        userWalletId: UserWalletId,
        network: Network,
        from: Instant,
        scope: CoroutineScope,
    ): ((address: String, dumped: DumpedAddress) -> CsvAddressLoader)? {
        walletManagersFacade.getEtherscanHistoryProvider(userWalletId, network)?.let { provider ->
            return { address, dumped ->
                loaderFactory.create(
                    provider = provider,
                    address = address,
                    dumped = dumped,
                    from = from,
                    userWalletId = userWalletId,
                    scope = scope,
                )
            }
        }
        walletManagersFacade.getBlockBookHistoryProvider(userWalletId, network)?.let { provider ->
            return { address, dumped ->
                blockBookLoaderFactory.create(
                    provider = provider,
                    address = address,
                    dumped = dumped,
                    from = from,
                    userWalletId = userWalletId,
                    scope = scope,
                )
            }
        }
        walletManagersFacade.getSolanaHistoryProvider(userWalletId, network)?.let { provider ->
            return { address, dumped ->
                solanaLoaderFactory.create(
                    provider = provider,
                    address = address,
                    dumped = dumped,
                    from = from,
                    userWalletId = userWalletId,
                    scope = scope,
                )
            }
        }

        walletManagersFacade.getXrpHistoryProvider(userWalletId, network)?.let { provider ->
            return { address, dumped ->
                xrpLoaderFactory.create(
                    provider = provider,
                    address = address,
                    dumped = dumped,
                    from = from,
                    userWalletId = userWalletId,
                    scope = scope,
                )
            }
        }

        return null
    }
}