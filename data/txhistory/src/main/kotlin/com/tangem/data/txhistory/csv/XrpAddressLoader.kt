package com.tangem.data.txhistory.csv

import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressHistoryProvider
import com.tangem.data.txhistory.csv.blockpit.BlockpitCsvWriter
import com.tangem.data.txhistory.csv.blockpit.BlockpitInfo
import com.tangem.data.txhistory.csv.blockpit.BlockpitIntegrationName
import com.tangem.data.txhistory.csv.blockpit.BlockpitPage
import com.tangem.data.txhistory.csv.blockpit.BlockpitRowConverter
import com.tangem.data.txhistory.csv.blockpit.BlockpitSource
import com.tangem.data.txhistory.retry.LoadGaveUpException
import com.tangem.data.txhistory.retry.LoadRetry
import com.tangem.data.txhistory.type.TxTypeContext
import com.tangem.data.txhistory.type.TxTypeDetector
import com.tangem.data.txhistory.xrp.repository.DefaultXrpHistoryRepository
import com.tangem.data.txhistory.xrp.repository.XrpLoadedPage
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.XrpHistoryCursor
import com.tangem.domain.txhistory.models.XrpHistoryQuery
import com.tangem.domain.txhistory.models.XrpLoadState
import com.tangem.domain.txhistory.models.XrpTransaction
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import java.io.File
import java.time.Instant

/**
 * Loads the XRP Ledger history of one account and returns when it is loaded. The node lists every transaction of the
 * account, a change of a trust line included, in one list, so there is nothing else to ask for. A list that was loaded
 * before is not asked for again, and one that was interrupted goes on from the last page that was stored.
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
internal class XrpAddressLoader @AssistedInject constructor(
    @Assisted private val provider: XrpAddressHistoryProvider,
    @Assisted private val address: String,
    @Assisted private val dumped: DumpedAddress,
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val scope: CoroutineScope,
    @Assisted from: Instant?,
    private val repository: DefaultXrpHistoryRepository,
    private val blockpitCsvWriter: BlockpitCsvWriter,
    private val retry: LoadRetry,
    txTypeDetectorFactory: TxTypeDetector.Factory,
) : CsvAddressLoader {

    private val network get() = dumped.coin.network
    private val fromSeconds = from?.epochSecond

    /**

     * with the loader and lives as long as the loader's [scope].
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
        var marker: String? = when (val state = repository.getLoadState(network, address)) {
            XrpLoadState.Completed -> return
            XrpLoadState.NotStarted -> null
            is XrpLoadState.InProgress -> state.marker
        }

        do {
            val loaded = loadPageWithRetries(marker)
            marker = if (loaded.isPastPeriodStart()) null else loaded.nextMarker
        } while (marker != null)
    }

    /**
     * Appends the stored history of the address to [file] in the Blockpit manual import format: a row for a
     * transaction, or for each asset it moved. The stored pages are read from the newest transaction down to the start of the period.
     */
    override suspend fun writeBlockpitCsv(file: File, walletName: String) {
        val query = XrpHistoryQuery(coin = dumped.coin, address = address)
        val rowConverter = BlockpitRowConverter(
            coin = dumped.coin,
            integrationName = BlockpitIntegrationName.of(walletName, dumped.accountName, dumped.network.name),
            address = address,
        )

        blockpitCsvWriter.appendRows(
            file = file,
            fromSeconds = fromSeconds,
            timestampMillisOf = XrpTransaction::timestampMillis,
            toRows = { transaction ->
                val (type, feeType) = txTypeDetector.detect(transaction)
                val info = BlockpitInfo.of(
                    tx = transaction,
                    address = address,
                    coin = dumped.coin,
                    symbolOf = { contract -> txTypeDetector.symbolOf(contract, isCaseSensitive = true) },
                )

                rowConverter.convert(
                    info = info,
                    type = type,
                    feeType = feeType,
                    source = BlockpitSource.xrp(transaction, address),
                )
            },
        ) { cursor: XrpHistoryCursor? ->
            val page = repository.getTransactionsPage(query, cursor, PAGE_LEDGERS)

            BlockpitPage(transactions = page.transactions, nextCursor = page.nextCursor)
        }
    }

    private suspend fun loadPageWithRetries(marker: String?): XrpLoadedPage {
        return retry.run(description = "a page of $address") {
            repository.loadTransactionsPage(
                provider = provider,
                network = network,
                address = address,
                marker = marker,
            )
        }
    }

    private fun XrpLoadedPage.isPastPeriodStart(): Boolean {
        val oldest = oldestTimestampSeconds ?: return false

        return fromSeconds != null && oldest < fromSeconds
    }

    private companion object {
        const val PAGE_LEDGERS = 200
    }

    @AssistedFactory
    interface Factory {

        fun create(
            provider: XrpAddressHistoryProvider,
            address: String,
            dumped: DumpedAddress,
            from: Instant?,
            userWalletId: UserWalletId,
            scope: CoroutineScope,
        ): XrpAddressLoader
    }
}