package com.tangem.data.txhistory.csv

import com.tangem.blockchain.transactionhistory.blockchains.blockbook.BlockBookAddressHistoryProvider
import com.tangem.data.txhistory.blockbook.repository.BlockBookLoadedPage
import com.tangem.data.txhistory.blockbook.repository.DefaultBlockBookHistoryRepository
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.csv.blockpit.BlockpitInfo
import com.tangem.data.txhistory.csv.blockpit.BlockpitIntegrationName
import com.tangem.data.txhistory.csv.blockpit.BlockpitPage
import com.tangem.data.txhistory.csv.blockpit.BlockpitRowConverter
import com.tangem.data.txhistory.csv.blockpit.BlockpitSource
import com.tangem.data.txhistory.csv.blockpit.walletTokensOf
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.BlockBookHistoryCursor
import com.tangem.domain.txhistory.models.BlockBookHistoryQuery
import com.tangem.domain.txhistory.models.BlockBookLoadState
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.DumpedAddress
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import java.io.File
import java.time.Instant

/**
 * Loads the BlockBook list of one address and returns when it is loaded. A list that was loaded before is not asked
 * for again, and one that was interrupted goes on from the last page that was stored.
 *
 * The list goes from the newest transactions to the oldest. With [from] set, it stops at the first page that holds a
 * transaction older than [from]; that page is stored whole, so a few older transactions are stored too. Without it
 * the list goes on to its end.
 *
 * A page that fails is asked for again, up to three times with growing pauses, see [LoadRetry]; the list never starts over.
 * A page that fails on every try ends the loading of the address with [LoadGaveUpException], what was stored stays.
 *
 * @param from the oldest moment the history is needed from, `null` for the whole history
 */
@Suppress("LongParameterList")
internal class BlockBookAddressLoader @AssistedInject constructor(
    @Assisted private val provider: BlockBookAddressHistoryProvider,
    @Assisted private val address: String,
    @Assisted private val dumped: DumpedAddress,
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val scope: CoroutineScope,
    @Assisted from: Instant?,
    private val repository: DefaultBlockBookHistoryRepository,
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
        var page: Int? = when (val state = repository.getLoadState(network, address)) {
            BlockBookLoadState.Completed -> return
            BlockBookLoadState.NotStarted -> null
            is BlockBookLoadState.InProgress -> state.nextPage
        }

        do {
            val loaded = loadPageWithRetries(page)
            page = if (loaded.isPastPeriodStart()) null else loaded.nextPage
        } while (page != null)
    }

    /**
     * Appends the stored history of the address to [file] in the Blockpit manual import format: a row for a
     * transaction, or for each asset it moved. The stored pages are read from the newest transaction down to the start of the period.
     */
    override suspend fun writeBlockpitCsv(file: File, walletName: String) {
        val query = BlockBookHistoryQuery(
            coin = dumped.coin,
            address = address,
            tokens = dumped.tokens.toSet(),
            sentContracts = repository.getSentContracts(
                network = network,
                address = address,
                gaslessFees = txTypeDetector.gaslessFees(dumped.tokens),
            ),
        )
        val rowConverter = BlockpitRowConverter(
            coin = dumped.coin,
            integrationName = BlockpitIntegrationName.of(walletName, dumped.accountName, dumped.network.name),
            address = address,
            isWalletToken = walletTokensOf(query.tokens, query.sentContracts),
        )
        blockpitCsvWriter.appendRows(
            file = file,
            fromSeconds = fromSeconds,
            timestampMillisOf = BlockBookTransaction::timestampMillis,
            toRows = { transaction ->
                val (type, feeType) = txTypeDetector.detect(transaction)
                val info = BlockpitInfo.of(
                    tx = transaction,
                    address = address,
                    coin = dumped.coin,
                    symbolOf = { contract -> txTypeDetector.symbolOf(contract) },
                )

                rowConverter.convert(
                    info = info,
                    type = type,
                    feeType = feeType,
                    source = BlockpitSource.blockBook(transaction, address),
                )
            },
        ) { cursor: BlockBookHistoryCursor? ->
            val page = repository.getTransactionsPage(query, cursor, PAGE_BLOCKS)

            BlockpitPage(transactions = page.transactions, nextCursor = page.nextCursor)
        }
    }

    private suspend fun loadPageWithRetries(page: Int?): BlockBookLoadedPage {
        return retry.run(description = "a page of $address") {
            repository.loadTransactionsPage(provider = provider, network = network, address = address, page = page)
        }
    }

    private fun BlockBookLoadedPage.isPastPeriodStart(): Boolean {
        val oldest = oldestTimestampSeconds ?: return false

        return fromSeconds != null && oldest < fromSeconds
    }

    private companion object {
        const val PAGE_BLOCKS = 200
    }

    @AssistedFactory
    interface Factory {

        fun create(
            provider: BlockBookAddressHistoryProvider,
            address: String,
            dumped: DumpedAddress,
            from: Instant?,
            userWalletId: UserWalletId,
            scope: CoroutineScope,
        ): BlockBookAddressLoader
    }
}