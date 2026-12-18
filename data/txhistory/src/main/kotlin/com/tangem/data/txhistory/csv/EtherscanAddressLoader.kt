package com.tangem.data.txhistory.csv

import com.tangem.blockchain.transactionhistory.blockchains.etherscan.EtherscanAddressHistoryProvider
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.csv.blockpit.BlockpitIntegrationName
import com.tangem.data.txhistory.csv.blockpit.walletTokensOf
import com.tangem.data.txhistory.etherscan.repository.DefaultEtherscanHistoryRepository
import com.tangem.data.txhistory.etherscan.repository.EtherscanLoadedPage
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.EtherscanHistoryQuery
import com.tangem.domain.txhistory.models.EtherscanLoadState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant

/**
 * Loads the three explorer lists of one address, all at once, and returns when all of them are loaded. A list that was
 * loaded before is not asked for again, and one that was interrupted goes on from the last page that was stored.
 *
 * The lists go from the newest transactions to the oldest. With [from] set, a list stops at the first page that holds
 * a transaction older than [from]; that page is stored whole, so a few older transactions are stored too. Without it
 * a list goes on to its end. The upper bound is always the present: the first page starts at the latest block.
 *
 * The explorer cannot be asked for a set of tokens, so the lists are loaded whole whatever the tokens of the dump are.
 *
 * A page that fails is asked for again, up to three times with growing pauses, see [LoadRetry]; the list never starts over.
 * A page that fails on every try ends the loading of the address with [LoadGaveUpException], what was stored stays.
 *
 * @param from the oldest moment the history is needed from, `null` for the whole history
 */
@Suppress("LongParameterList")
internal class EtherscanAddressLoader @AssistedInject constructor(
    @Assisted private val provider: EtherscanAddressHistoryProvider,
    @Assisted private val address: String,
    @Assisted private val dumped: DumpedAddress,
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val scope: CoroutineScope,
    @Assisted from: Instant?,
    private val repository: DefaultEtherscanHistoryRepository,
    private val blockpitCsvWriter: BlockpitCsvWriter,
    private val retry: LoadRetry,
    txTypeDetectorFactory: TxTypeDetector.Factory,
) : CsvAddressLoader {

    private val network get() = dumped.coin.network
    private val fromSeconds = from?.epochSecond

    /**

     * with the loader and starts loading what it needs at once; it lives as long as the loader's [scope].
     */
    internal val txTypeDetector: TxTypeDetector = txTypeDetectorFactory.create(
        TxTypeContext(
            address = address,
            coin = dumped.coin,
            userWalletId = userWalletId,
            scope = scope,
            tokens = dumped.tokens,
        ),
    )

    override suspend fun load() {
        val states = repository.getLoadStates(network, address)

        coroutineScope {
            launch {
                loadList(states.normal) { endBlock ->
                    repository.loadNormalTransactionsPage(
                        provider = provider,
                        network = network,
                        address = address,
                        endBlock = endBlock,
                    )
                }
            }
            launch {
                loadList(states.token) { endBlock ->
                    repository.loadTokenTransfersPage(
                        provider = provider,
                        network = network,
                        address = address,
                        endBlock = endBlock,
                    )
                }
            }
            launch {
                loadList(states.internal) { endBlock ->
                    repository.loadInternalTransactionsPage(
                        provider = provider,
                        network = network,
                        address = address,
                        endBlock = endBlock,
                    )
                }
            }
        }
    }

    /**
     * Appends the stored history of the address to [file] in the Blockpit manual import format: a row for a
     * transaction, or for each asset it moved. The stored pages are read from the newest transaction down to the start of the period.
     *
     * @param walletName the name of the wallet the address belongs to, a part of the Integration Name of the rows
     */
    override suspend fun writeBlockpitCsv(file: File, walletName: String) {
        val query = EtherscanHistoryQuery(
            coin = dumped.coin,
            address = address,
            tokens = dumped.tokens.toSet(),
            sentContracts = repository.getSentContracts(
                network = network,
                address = address,
                gaslessFees = txTypeDetector.gaslessFees(dumped.tokens),
            ),
        )

        blockpitCsvWriter.append(
            file = file,
            coin = dumped.coin,
            fromSeconds = fromSeconds,
            integrationName = BlockpitIntegrationName.of(walletName, dumped.accountName, dumped.network.name),
            address = address,
            detectType = txTypeDetector::detect,
            symbolOf = { contract -> txTypeDetector.symbolOf(contract) },
            isWalletToken = walletTokensOf(query.tokens, query.sentContracts),
        ) { cursor ->
            repository.getTransactionsPage(query, cursor, PAGE_BLOCKS)
        }
    }

    private suspend fun loadList(
        state: EtherscanLoadState,
        loadPage: suspend (endBlock: Long?) -> EtherscanLoadedPage,
    ) {
        var endBlock: Long? = when (state) {
            EtherscanLoadState.Completed -> return
            EtherscanLoadState.NotStarted -> null
            is EtherscanLoadState.InProgress -> state.nextEndBlock
        }

        do {
            val page = loadPageWithRetries(endBlock, loadPage)
            endBlock = if (page.isPastPeriodStart()) null else page.nextEndBlock
        } while (endBlock != null)
    }

    private suspend fun loadPageWithRetries(
        endBlock: Long?,
        loadPage: suspend (endBlock: Long?) -> EtherscanLoadedPage,
    ): EtherscanLoadedPage {
        return retry.run(description = "a page of $address") { loadPage(endBlock) }
    }

    private fun EtherscanLoadedPage.isPastPeriodStart(): Boolean {
        val oldest = oldestTimestampSeconds ?: return false

        return fromSeconds != null && oldest < fromSeconds
    }

    private companion object {
        const val PAGE_BLOCKS = 200
    }

    @AssistedFactory
    interface Factory {

        fun create(
            provider: EtherscanAddressHistoryProvider,
            address: String,
            dumped: DumpedAddress,
            from: Instant?,
            userWalletId: UserWalletId,
            scope: CoroutineScope,
        ): EtherscanAddressLoader
    }
}