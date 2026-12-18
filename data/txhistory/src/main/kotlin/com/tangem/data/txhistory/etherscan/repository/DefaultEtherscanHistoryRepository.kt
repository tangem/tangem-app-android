package com.tangem.data.txhistory.etherscan.repository

import androidx.room.withTransaction
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.etherscan.EtherscanAddressHistoryProvider
import com.tangem.blockchain.transactionhistory.blockchains.etherscan.EtherscanPage
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.data.txhistory.etherscan.converter.*
import com.tangem.data.txhistory.type.GaslessFees
import com.tangem.data.txhistory.type.toSentContracts
import com.tangem.domain.models.network.Network
import com.tangem.domain.txhistory.models.*
import com.tangem.store.datasource.txhistory.etherscan.db.EtherscanHistoryDatabase
import com.tangem.store.datasource.txhistory.etherscan.db.dao.EtherscanHistoryDao
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanLoadStateEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanStream
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity
import javax.inject.Inject

/**
 * Keeps the Etherscan lists of an address on the device and reads them back as [EtherscanTransaction]s, newest first.
 *
 * The three `load…Page` methods fill the storage, one list each, and keep how far each list has come, so that an
 * interrupted loading goes on from there ([getLoadStates]). The explorer cannot be asked for a set of tokens, so the
 * lists are stored whole and the reading methods pick the tokens the user has and those the address sent itself
 * ([getSentContracts]).
 *
 * Every read is one database transaction: the three lists of a window are read from one state even while a page of
 * the history is being written. A page is written together with the state of its list in one transaction, so a loading
 * that was interrupted goes on from the last page that was stored whole.
 */
internal class DefaultEtherscanHistoryRepository @Inject constructor(
    private val database: EtherscanHistoryDatabase,
    private val dao: EtherscanHistoryDao,
) {

    private class Target(
        val chainId: Long,
        val address: String,
        val contractAddresses: Set<String>,
        val converter: EtherscanTransactionConverter,
    )

    /**
     * Asks [provider] for one page of the `txlist` of [address] and stores it; a record that is stored already is
     * overwritten. The page and the state of the list are written in one transaction. Start with `endBlock = null` and
     * go on with the `nextEndBlock` of the returned page until it is `null`, or with the `nextEndBlock` of
     * [getLoadStates].
     *
     * @param endBlock inclusive upper bound of the page: `null` for the latest block, else the `nextEndBlock` the
     * previous call returned
     * @return the stored transactions of the page, and the `endBlock` of the next page, `null` when the list is
     * exhausted
     * @throws IllegalArgumentException when the network has no chain id; the failure of the provider is thrown as
     * it is. Nothing is stored in either case
     */
    suspend fun loadNormalTransactionsPage(
        provider: EtherscanAddressHistoryProvider,
        network: Network,
        address: String,
        endBlock: Long?,
    ): EtherscanLoadedPage = loadPage(
        network = network,
        address = address,
        stream = EtherscanStream.Normal,
        request = { provider.getNormalTransactionsPage(address, endBlock) },
        toEntities = { records, chainId -> records.toNormalTxEntities(chainId, address) },
        toLoaded = EtherscanNormalTxEntity::toLoaded,
        upsert = dao::upsertNormalTxs,
    )

    /** The same as [loadNormalTransactionsPage] for `tokentx`, the ERC-20 transfers of every token */
    suspend fun loadTokenTransfersPage(
        provider: EtherscanAddressHistoryProvider,
        network: Network,
        address: String,
        endBlock: Long?,
    ): EtherscanLoadedPage = loadPage(
        network = network,
        address = address,
        stream = EtherscanStream.Token,
        request = { provider.getTokenTransfersPage(address, endBlock) },
        toEntities = { records, chainId -> records.toTokenTxEntities(chainId, address) },
        toLoaded = EtherscanTokenTxEntity::toLoaded,
        upsert = dao::upsertTokenTxs,
    )

    /** The same as [loadNormalTransactionsPage] for `txlistinternal`, the coin that contracts moved */
    suspend fun loadInternalTransactionsPage(
        provider: EtherscanAddressHistoryProvider,
        network: Network,
        address: String,
        endBlock: Long?,
    ): EtherscanLoadedPage = loadPage(
        network = network,
        address = address,
        stream = EtherscanStream.Internal,
        request = { provider.getInternalTransactionsPage(address, endBlock) },
        toEntities = { records, chainId -> records.toInternalTxEntities(chainId, address) },
        toLoaded = EtherscanInternalTxEntity::toLoaded,
        upsert = dao::upsertInternalTxs,
    )

    /**
     * Where the loading of each list of [address] stands. A list that was never loaded is not started, and so is every
     * list of a network without a chain id.
     */
    suspend fun getLoadStates(network: Network, address: String): EtherscanLoadStates {
        val chainId = network.chainId() ?: return NOT_STARTED
        val states = dao.getLoadStates(chainId, address).associateBy(EtherscanLoadStateEntity::stream)

        return EtherscanLoadStates(
            normal = states[EtherscanStream.Normal].toLoadState(),
            token = states[EtherscanStream.Token].toLoadState(),
            internal = states[EtherscanStream.Internal].toLoadState(),
        )
    }

    /**
     * Removes everything stored: the records and where the loading of each list has come, of every address. Blocks the
     * calling thread, so it must not be called on the main thread.
     */
    fun clearAll() {
        database.clearAllTables()
    }

    /**
     * The contracts of the tokens [address] sent itself, read from the whole stored history, see [toSentContracts].
     * Read it once for an address and not for a window: what the address sent in one window came to it in another. A
     * network without a chain id has nothing stored: empty.
     */
    suspend fun getSentContracts(network: Network, address: String, gaslessFees: GaslessFees): Set<String> {
        val chainId = network.chainId() ?: return emptySet()

        return dao.getSentTokenTransfers(chainId, address).toSentContracts(gaslessFees)
    }

    /** The whole stored history of the [query]. A network without a chain id has nothing stored: empty */
    suspend fun getTransactions(query: EtherscanHistoryQuery): List<EtherscanTransaction> {
        val target = query.toTarget() ?: return emptyList()

        return database.withTransaction {
            target.converter.convert(readRows(target, fromBlock = FIRST_BLOCK, toBlock = LAST_BLOCK))
        }
    }

    /**
     * One window of the stored history of the [query], starting at [cursor] (`null` for the newest). A failure of the
     * database is thrown.
     *
     * @param limit how many blocks with records the window covers: a block comes whole, so a window holds the
     * transactions of those blocks, not [limit] of them
     */
    suspend fun getTransactionsPage(
        query: EtherscanHistoryQuery,
        cursor: EtherscanHistoryCursor?,
        limit: Int,
    ): EtherscanTransactionsPage {
        require(limit in 1 until Int.MAX_VALUE) { "A page covers at least one block, but the limit is $limit" }
        val target = query.toTarget() ?: return EtherscanTransactionsPage(transactions = emptyList(), nextCursor = null)

        return database.withTransaction {
            val toBlock = cursor?.toBlock ?: LAST_BLOCK
            // One block more than the window tells whether there is a next page and where it starts
            val blocks = dao.getBlockNumbers(
                chainId = target.chainId,
                address = target.address,
                contractAddresses = target.contractAddresses,
                toBlock = toBlock,
                limit = limit + 1,
            )
            val windowStart = blocks.take(limit).lastOrNull()

            EtherscanTransactionsPage(
                transactions = if (windowStart == null) {
                    emptyList()
                } else {
                    target.converter.convert(readRows(target, fromBlock = windowStart, toBlock = toBlock))
                },
                nextCursor = blocks.getOrNull(limit)?.let(::EtherscanHistoryCursor),
            )
        }
    }

    /** A record that is stored already is overwritten: a page loaded again leaves no second copy */
    @Suppress("LongParameterList")
    private suspend fun <T, E> loadPage(
        network: Network,
        address: String,
        stream: EtherscanStream,
        request: suspend () -> Result<EtherscanPage<T>>,
        toEntities: (records: List<T>, chainId: Long) -> List<E>,
        toLoaded: (entity: E) -> EtherscanLoadedTransaction,
        upsert: suspend (entities: List<E>) -> Unit,
    ): EtherscanLoadedPage {
        val chainId = requireNotNull(network.chainId()) { "The network ${network.name} has no chain id" }
        val page = request().getOrThrow()
        val entities = toEntities(page.transactions, chainId)
        val state = EtherscanLoadStateEntity(
            chainId = chainId,
            address = address,
            stream = stream,
            nextEndBlock = page.nextEndBlock,
            isCompleted = page.nextEndBlock == null,
        )

        database.withTransaction {
            upsert(entities)
            dao.upsertLoadState(state)
        }
        return EtherscanLoadedPage(transactions = entities.map(toLoaded), nextEndBlock = page.nextEndBlock)
    }

    private fun <T> Result<T>.getOrThrow(): T = when (this) {
        is Result.Success -> data
        is Result.Failure -> throw error
    }

    private fun Network.chainId(): Long? = toBlockchain().getChainId()

    private fun EtherscanHistoryQuery.toTarget(): Target? {
        val chainId = coin.network.chainId() ?: return null
        return Target(
            chainId = chainId,
            address = address,
            contractAddresses = (tokens.map { it.contractAddress } + sentContracts)
                .distinctBy(String::lowercase)
                .toSet(),
            converter = EtherscanTransactionConverter(address = address, coinDecimals = coin.decimals),
        )
    }

    private suspend fun readRows(target: Target, fromBlock: Long, toBlock: Long) = EtherscanTransactionConverter.Rows(
        normal = dao.getNormalTxs(
            chainId = target.chainId,
            address = target.address,
            fromBlock = fromBlock,
            toBlock = toBlock,
        ),
        token = dao.getTokenTxs(
            chainId = target.chainId,
            address = target.address,
            contractAddresses = target.contractAddresses,
            fromBlock = fromBlock,
            toBlock = toBlock,
        ),
        internal = dao.getInternalTxs(
            chainId = target.chainId,
            address = target.address,
            fromBlock = fromBlock,
            toBlock = toBlock,
        ),
    )

    private companion object {
        const val FIRST_BLOCK = 0L
        const val LAST_BLOCK = Long.MAX_VALUE

        val NOT_STARTED = EtherscanLoadStates(
            normal = EtherscanLoadState.NotStarted,
            token = EtherscanLoadState.NotStarted,
            internal = EtherscanLoadState.NotStarted,
        )
    }
}

private fun EtherscanNormalTxEntity.toLoaded() = EtherscanLoadedTransaction(hash, blockNumber, timestampSeconds)

private fun EtherscanTokenTxEntity.toLoaded() = EtherscanLoadedTransaction(hash, blockNumber, timestampSeconds)

private fun EtherscanInternalTxEntity.toLoaded() = EtherscanLoadedTransaction(hash, blockNumber, timestampSeconds)