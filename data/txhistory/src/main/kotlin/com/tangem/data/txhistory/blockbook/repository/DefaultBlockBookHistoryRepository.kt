package com.tangem.data.txhistory.blockbook.repository

import androidx.room.withTransaction
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.blockbook.BlockBookAddressHistoryProvider
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.data.txhistory.blockbook.converter.BlockBookTransactionConverter
import com.tangem.data.txhistory.blockbook.converter.BlockBookTxRows
import com.tangem.data.txhistory.blockbook.converter.toLoadState
import com.tangem.data.txhistory.blockbook.converter.toRows
import com.tangem.data.txhistory.type.GaslessFees
import com.tangem.data.txhistory.type.toSentContracts
import com.tangem.domain.models.network.Network
import com.tangem.domain.txhistory.models.BlockBookHistoryCursor
import com.tangem.domain.txhistory.models.BlockBookHistoryQuery
import com.tangem.domain.txhistory.models.BlockBookLoadState
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.BlockBookTransactionsPage
import com.tangem.store.datasource.txhistory.blockbook.db.BlockBookHistoryDatabase
import com.tangem.store.datasource.txhistory.blockbook.db.dao.BlockBookHistoryDao
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookLoadStateEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import javax.inject.Inject

/**
 * Keeps the BlockBook list of an address on the device and reads it back as [BlockBookTransaction]s, newest first.
 *
 * [loadTransactionsPage] fills the storage, a page at a time, and keeps how far the list has come, so that an
 * interrupted loading goes on from there ([getLoadState]). A page is written together with the state of the list in
 * one transaction, so a loading that was interrupted goes on from the last page that was stored whole.
 *
 * Every read is one database transaction: the transactions and their parts of a window are read from one state even
 * while a page of the history is being written.
 */
internal class DefaultBlockBookHistoryRepository @Inject constructor(
    private val database: BlockBookHistoryDatabase,
    private val dao: BlockBookHistoryDao,
) {

    private class Target(
        val blockchain: String,
        val address: String,
        val contractAddresses: Set<String>,
        val converter: BlockBookTransactionConverter,
    )

    /**
     * Asks [provider] for one page of the transactions of [address] and stores it; a record that is stored already is
     * overwritten. The page and the state of the list are written in one transaction. Start with `page = null` and go
     * on with the `nextPage` of the returned page until it is `null`, or with the `nextPage` of [getLoadState]. The
     * pages are numbered, so a transaction that arrives while they are read comes twice: the second copy overwrites
     * the first.
     *
     * The token and internal transfers of a transaction are stored only when they have [address] or one of
     * [additionalAddresses] on a side, see [toRows].
     *
     * @param page the page to load: `null` for the first, else the `nextPage` the previous call returned
     * @param additionalAddresses other addresses of the wallet whose transfers stay too; none by default
     * @return the stored transactions of the page, and the number of the next page, `null` when the list is exhausted
     * @throws Throwable the failure of the provider as it is. Nothing is stored then
     */
    suspend fun loadTransactionsPage(
        provider: BlockBookAddressHistoryProvider,
        network: Network,
        address: String,
        page: Int?,
        additionalAddresses: Collection<String> = emptyList(),
    ): BlockBookLoadedPage {
        val blockchain = network.blockchainId()
        val loaded = provider.getTransactionsPage(address, page).getOrThrow()
        val rows = loaded.transactions.toRows(
            blockchain = blockchain,
            address = address,
            additionalAddresses = additionalAddresses,
            firstListPosition = ((page ?: FIRST_PAGE) - 1) * LIST_POSITIONS_PER_PAGE,
        )
        val state = BlockBookLoadStateEntity(
            blockchain = blockchain,
            address = address,
            nextPage = loaded.nextPage,
            isCompleted = loaded.nextPage == null,
        )

        database.withTransaction {
            store(rows)
            dao.upsertLoadState(state)
        }
        val storedTransactions = rows.map { row ->
            BlockBookLoadedTransaction(
                txid = row.tx.txid,
                blockHeight = row.tx.blockHeight,
                timestampSeconds = row.tx.blockTimeSeconds,
            )
        }

        return BlockBookLoadedPage(transactions = storedTransactions, nextPage = loaded.nextPage)
    }

    /** Where the loading of [address] stands. A list that was never loaded is not started */
    suspend fun getLoadState(network: Network, address: String): BlockBookLoadState {
        return dao.getLoadState(network.blockchainId(), address).toLoadState()
    }

    /**
     * Removes everything stored: the transactions and where the loading has come, of every address. Blocks the calling
     * thread, so it must not be called on the main thread.
     */
    fun clearAll() {
        database.clearAllTables()
    }

    /**
     * The contracts of the tokens [address] sent itself, read from the whole stored history, see [toSentContracts].
     * Read it once for an address and not for a window: what the address sent in one window came to it in another.
     */
    suspend fun getSentContracts(network: Network, address: String, gaslessFees: GaslessFees): Set<String> {
        return dao.getSentTokenTransfers(network.blockchainId(), address).toSentContracts(gaslessFees)
    }

    /** The whole stored history of the [query] */
    suspend fun getTransactions(query: BlockBookHistoryQuery): List<BlockBookTransaction> {
        val target = query.toTarget()

        return database.withTransaction {
            target.converter.convert(readRows(target, fromBlock = FIRST_BLOCK, toBlock = LAST_BLOCK))
        }
    }

    /**
     * One window of the stored history of the [query], starting at [cursor] (`null` for the newest). A failure of the
     * database is thrown.
     *
     * @param limit how many blocks with transactions the window covers: a block comes whole, so a window holds the
     * transactions of those blocks, not [limit] of them
     */
    suspend fun getTransactionsPage(
        query: BlockBookHistoryQuery,
        cursor: BlockBookHistoryCursor?,
        limit: Int,
    ): BlockBookTransactionsPage {
        require(limit in 1 until Int.MAX_VALUE) { "A page covers at least one block, but the limit is $limit" }
        val target = query.toTarget()

        return database.withTransaction {
            val toBlock = cursor?.toBlockHeight ?: LAST_BLOCK
            // One block more than the window tells whether there is a next page and where it starts
            val blocks = dao.getBlockHeights(
                blockchain = target.blockchain,
                address = target.address,
                toBlock = toBlock,
                limit = limit + 1,
            )
            val windowStart = blocks.take(limit).lastOrNull()

            BlockBookTransactionsPage(
                transactions = if (windowStart == null) {
                    emptyList()
                } else {
                    target.converter.convert(readRows(target, fromBlock = windowStart, toBlock = toBlock))
                },
                nextCursor = blocks.getOrNull(limit)?.let(::BlockBookHistoryCursor),
            )
        }
    }

    private suspend fun store(rows: List<BlockBookTxRows>) {
        dao.upsertTransactions(rows.map(BlockBookTxRows::tx))
        dao.upsertInputs(rows.flatMap(BlockBookTxRows::inputs))
        dao.upsertOutputs(rows.flatMap(BlockBookTxRows::outputs))
        dao.upsertTokenTransfers(rows.flatMap(BlockBookTxRows::tokenTransfers))
        dao.upsertInternalTransfers(rows.flatMap(BlockBookTxRows::internalTransfers))
        dao.upsertTronVotes(rows.flatMap(BlockBookTxRows::votes))
    }

    private fun <T> Result<T>.getOrThrow(): T = when (this) {
        is Result.Success -> data
        is Result.Failure -> throw error
    }

    private fun Network.blockchainId(): String = toBlockchain().id

    private fun BlockBookHistoryQuery.toTarget() = Target(
        blockchain = coin.network.blockchainId(),
        address = address,
        contractAddresses = (tokens.map { it.contractAddress } + sentContracts)
            .mapTo(mutableSetOf(), String::lowercase),
        converter = BlockBookTransactionConverter(address = address, coinDecimals = coin.decimals),
    )

    private suspend fun readRows(target: Target, fromBlock: Long, toBlock: Long): BlockBookTransactionConverter.Rows {
        val blockchain = target.blockchain
        val address = target.address

        return BlockBookTransactionConverter.Rows(
            transactions = dao.getTransactions(
                blockchain = blockchain,
                address = address,
                fromBlock = fromBlock,
                toBlock = toBlock,
            ),
            inputs = dao.getInputs(
                blockchain = blockchain,
                address = address,
                fromBlock = fromBlock,
                toBlock = toBlock,
            ),
            outputs = dao.getOutputs(
                blockchain = blockchain,
                address = address,
                fromBlock = fromBlock,
                toBlock = toBlock,
            ),
            tokenTransfers = dao.getTokenTransfers(
                blockchain = blockchain,
                address = address,
                fromBlock = fromBlock,
                toBlock = toBlock,
            ),
            internalTransfers = dao.getInternalTransfers(
                blockchain = blockchain,
                address = address,
                fromBlock = fromBlock,
                toBlock = toBlock,
            ),
            votes = dao.getTronVotes(
                blockchain = blockchain,
                address = address,
                fromBlock = fromBlock,
                toBlock = toBlock,
            ),
        ).withoutForeignTokenTransactions(target.contractAddresses)
    }

    /**
     * BlockBook lists a transaction for an address when any transfer of it has the address on a side, so a token that
     * nobody asked for can bring a transaction in: whoever makes up a token can send it to any address. A transaction
     * whose only record of the address is a transfer of a token that is not in [contracts] is no part of the history
     * of the user and is dropped with all its parts.
     *
     * A transfer of zero does not count as one of a token in [contracts]: anybody can make it of a real token in the
     * name of any address, and spam does so next to the transfer of its made-up token.
     */
    private fun BlockBookTransactionConverter.Rows.withoutForeignTokenTransactions(
        contracts: Set<String>,
    ): BlockBookTransactionConverter.Rows {
        val ownTxids = buildSet {
            inputs.filter { it.isOwn == true }.mapTo(this) { it.txid }
            outputs.filter { it.isOwn == true }.mapTo(this) { it.txid }
            internalTransfers.mapTo(this) { it.txid }
            votes.mapTo(this) { it.txid }
            tokenTransfers.filter { it.hasAmount() && it.contractAddress?.lowercase() in contracts }
                .mapTo(this) { it.txid }
        }
        val foreignTxids = tokenTransfers.mapTo(mutableSetOf()) { it.txid } - ownTxids
        if (foreignTxids.isEmpty()) return this

        return BlockBookTransactionConverter.Rows(
            transactions = transactions.filterNot { it.txid in foreignTxids },
            inputs = inputs.filterNot { it.txid in foreignTxids },
            outputs = outputs.filterNot { it.txid in foreignTxids },
            tokenTransfers = tokenTransfers.filterNot { it.txid in foreignTxids },
            internalTransfers = internalTransfers,
            votes = votes,
        )
    }

    private fun BlockBookTokenTransferEntity.hasAmount(): Boolean = !value.isNullOrEmpty() && value != ZERO_AMOUNT

    private companion object {
        const val ZERO_AMOUNT = "0"
        const val FIRST_PAGE = 1

        /**
         * The most BlockBook puts on a page, so the places of one page never reach those of the next, whatever the
         * size of the page is
         */
        const val LIST_POSITIONS_PER_PAGE = 1_000
        const val FIRST_BLOCK = 0L
        const val LAST_BLOCK = Long.MAX_VALUE
    }
}