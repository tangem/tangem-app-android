package com.tangem.data.txhistory.xrp.repository

import androidx.room.withTransaction
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressHistoryProvider
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.data.txhistory.xrp.converter.RIPPLE_EPOCH_OFFSET_SECONDS
import com.tangem.data.txhistory.xrp.converter.XrpTransactionConverter
import com.tangem.data.txhistory.xrp.converter.XrpTxRows
import com.tangem.data.txhistory.xrp.converter.toLoadState
import com.tangem.data.txhistory.xrp.converter.toRows
import com.tangem.domain.models.network.Network
import com.tangem.domain.txhistory.models.XrpHistoryCursor
import com.tangem.domain.txhistory.models.XrpHistoryQuery
import com.tangem.domain.txhistory.models.XrpLoadState
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.domain.txhistory.models.XrpTransactionsPage
import com.tangem.store.datasource.txhistory.xrp.db.XrpHistoryDatabase
import com.tangem.store.datasource.txhistory.xrp.db.dao.XrpHistoryDao
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpLoadStateEntity
import javax.inject.Inject

/**
 * Keeps the XRP Ledger history of an account on the device and reads it back as [XrpTransaction]s, newest first.
 *
 * [loadTransactionsPage] fills the storage, a page at a time, and keeps how far the list has come, so that an
 * interrupted loading goes on from there ([getLoadState]). A page is written together with the state of the list in
 * one transaction, so a loading that was interrupted goes on from the last page that was stored whole.
 *
 * Every read is one database transaction: the transactions and their objects of a window are read from one state even
 * while a page of the history is being written.
 */
internal class DefaultXrpHistoryRepository @Inject constructor(
    private val database: XrpHistoryDatabase,
    private val dao: XrpHistoryDao,
) {

    /**
     * Asks [provider] for one page of the transactions of [address] and stores it; a record that is stored already is
     * overwritten. The page and the state of the list are written in one transaction. Start with `marker = null` and go
     * on with the `nextMarker` of the returned page until it is `null`, or with the marker of [getLoadState].
     *
     * Of what a transaction did to the ledger only the objects of [address] are stored, see [toRows].
     *
     * @param marker where the page starts: `null` for the first, else the `nextMarker` the previous call returned
     * @return the stored transactions of the page, and the marker of the next one, `null` when the list is exhausted
     * @throws Throwable the failure of the provider as it is. Nothing is stored then
     */
    suspend fun loadTransactionsPage(
        provider: XrpAddressHistoryProvider,
        network: Network,
        address: String,
        marker: String?,
    ): XrpLoadedPage {
        val blockchain = network.blockchainId()
        val loaded = provider.getTransactionsPage(address, marker).getOrThrow()
        val rows = loaded.transactions.toRows(blockchain = blockchain, address = address)
        val state = XrpLoadStateEntity(
            blockchain = blockchain,
            address = address,
            nextMarker = loaded.nextMarker,
            isCompleted = loaded.nextMarker == null,
        )

        database.withTransaction {
            store(rows)
            dao.upsertLoadState(state)
        }
        val storedTransactions = rows.map { row ->
            XrpLoadedTransaction(
                hash = row.tx.hash,
                ledgerIndex = row.tx.ledgerIndex,
                timestampSeconds = row.tx.dateRippleSeconds?.plus(RIPPLE_EPOCH_OFFSET_SECONDS),
            )
        }

        return XrpLoadedPage(transactions = storedTransactions, nextMarker = loaded.nextMarker)
    }

    /** Where the loading of [address] stands. A list that was never loaded is not started */
    suspend fun getLoadState(network: Network, address: String): XrpLoadState {
        return dao.getLoadState(network.blockchainId(), address).toLoadState()
    }

    /**
     * Removes everything stored: the transactions and where the loading has come, of every account. Blocks the calling
     * thread, so it must not be called on the main thread.
     */
    fun clearAll() {
        database.clearAllTables()
    }

    /** The whole stored history of the [query] */
    suspend fun getTransactions(query: XrpHistoryQuery): List<XrpTransaction> {
        val converter = query.toConverter()

        return database.withTransaction {
            converter.convert(readRows(query, fromLedger = FIRST_LEDGER, toLedger = LAST_LEDGER))
        }
    }

    /**
     * One window of the stored history of the [query], starting at [cursor] (`null` for the newest). A failure of the
     * database is thrown.
     *
     * @param limit how many ledgers with transactions the window covers: a ledger comes whole, so a window holds the
     * transactions of those ledgers, not [limit] of them
     */
    suspend fun getTransactionsPage(
        query: XrpHistoryQuery,
        cursor: XrpHistoryCursor?,
        limit: Int,
    ): XrpTransactionsPage {
        require(limit in 1 until Int.MAX_VALUE) { "A page covers at least one ledger, but the limit is $limit" }
        val converter = query.toConverter()

        return database.withTransaction {
            val toLedger = cursor?.toLedgerIndex ?: LAST_LEDGER
            // One ledger more than the window tells whether there is a next page and where it starts
            val ledgers = dao.getLedgers(
                blockchain = query.coin.network.blockchainId(),
                address = query.address,
                toLedger = toLedger,
                limit = limit + 1,
            )
            val windowStart = ledgers.take(limit).lastOrNull()

            XrpTransactionsPage(
                transactions = if (windowStart == null) {
                    emptyList()
                } else {
                    converter.convert(readRows(query, fromLedger = windowStart, toLedger = toLedger))
                },
                nextCursor = ledgers.getOrNull(limit)?.let(::XrpHistoryCursor),
            )
        }
    }

    private suspend fun store(rows: List<XrpTxRows>) {
        dao.upsertTransactions(rows.map(XrpTxRows::tx))
        dao.upsertNodes(rows.flatMap(XrpTxRows::nodes))
    }

    private fun <T> Result<T>.getOrThrow(): T = when (this) {
        is Result.Success -> data
        is Result.Failure -> throw error
    }

    private fun Network.blockchainId(): String = toBlockchain().id

    private fun XrpHistoryQuery.toConverter() = XrpTransactionConverter(coinDecimals = coin.decimals)

    private suspend fun readRows(
        query: XrpHistoryQuery,
        fromLedger: Long,
        toLedger: Long,
    ): XrpTransactionConverter.Rows {
        val blockchain = query.coin.network.blockchainId()
        val address = query.address

        return XrpTransactionConverter.Rows(
            transactions = dao.getTransactions(
                blockchain = blockchain,
                address = address,
                fromLedger = fromLedger,
                toLedger = toLedger,
            ),
            nodes = dao.getNodes(
                blockchain = blockchain,
                address = address,
                fromLedger = fromLedger,
                toLedger = toLedger,
            ),
        )
    }

    private companion object {
        const val FIRST_LEDGER = 0L
        const val LAST_LEDGER = Long.MAX_VALUE
    }
}