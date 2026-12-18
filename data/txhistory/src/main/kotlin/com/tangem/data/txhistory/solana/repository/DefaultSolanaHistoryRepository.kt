package com.tangem.data.txhistory.solana.repository

import androidx.room.withTransaction
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.transactionhistory.blockchains.solana.SolanaAddressHistoryProvider
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.data.txhistory.solana.converter.SolanaTransactionConverter
import com.tangem.data.txhistory.solana.converter.SolanaTxRows
import com.tangem.data.txhistory.solana.converter.sentMintsOf
import com.tangem.data.txhistory.solana.converter.toLoadState
import com.tangem.data.txhistory.solana.converter.toRows
import com.tangem.data.txhistory.solana.converter.tokenChangesOf
import com.tangem.domain.models.network.Network
import com.tangem.domain.txhistory.models.SolanaHistoryCursor
import com.tangem.domain.txhistory.models.SolanaHistoryQuery
import com.tangem.domain.txhistory.models.SolanaLoadState
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.SolanaTransactionsPage
import com.tangem.store.datasource.txhistory.solana.db.SolanaHistoryDatabase
import com.tangem.store.datasource.txhistory.solana.db.dao.SolanaHistoryDao
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaAccountEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaLoadStateEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import javax.inject.Inject

/**
 * Keeps the Solana history of a wallet on the device and reads it back as [SolanaTransaction]s, newest first.
 *
 * The history of a wallet is the lists of the wallet and of the associated token account of each token, because a
 * transaction of a token account does not always name the wallet. [loadTransactionsPage] fills the storage one page of one such list at
 * a time and keeps how far that list has come, so that an interrupted loading goes on from there ([getLoadState]). A
 * transaction that two lists have is stored once, under the wallet.
 *
 * A page is written together with the state of its list in one transaction. Every read is one database transaction: the
 * transactions and their parts of a window are read from one state even while a page of the history is being written.
 */
internal class DefaultSolanaHistoryRepository @Inject constructor(
    private val database: SolanaHistoryDatabase,
    private val dao: SolanaHistoryDao,
) {

    /**
     * Asks [provider] for one page of the list of [account] and stores it; a record that is stored already is
     * overwritten. The page and the state of the list are written in one transaction. Start with
     * `paginationToken = null` and go on with the `nextPaginationToken` of the returned page until it is `null`, or
     * with the one of [getLoadState].
     *
     * @param address the wallet the history is loaded for: it keys the stored rows
     * @param account the account the node is asked about: [address] itself or one of its token accounts
     * @param paginationToken the token of the page to load: `null` for the first, else the `nextPaginationToken` the
     * previous call returned
     * @param fromTimeSeconds Unix time of the oldest block the history is wanted from, `null` for all of it. Keep it the
     * same for all pages of a list
     * @return the stored transactions of the page, and the token of the next page, `null` when the list is exhausted
     * @throws Throwable the failure of the provider as it is. Nothing is stored then
     */
    @Suppress("LongParameterList")
    suspend fun loadTransactionsPage(
        provider: SolanaAddressHistoryProvider,
        network: Network,
        address: String,
        account: String,
        paginationToken: String?,
        fromTimeSeconds: Long?,
    ): SolanaLoadedPage {
        val blockchain = network.blockchainId()
        val loaded = provider.getTransactionsPage(account, paginationToken, fromTimeSeconds).getOrThrow()
        val rows = loaded.transactions.toRows(blockchain = blockchain, address = address)
        val state = SolanaLoadStateEntity(
            blockchain = blockchain,
            address = address,
            sourceAccount = account,
            nextPaginationToken = loaded.nextPaginationToken,
            isCompleted = loaded.nextPaginationToken == null,
        )

        database.withTransaction {
            store(rows)
            dao.upsertLoadState(state)
        }
        val storedTransactions = rows.map { row ->
            SolanaLoadedTransaction(
                signature = row.tx.signature,
                slot = row.tx.slot,
                timestampSeconds = row.tx.blockTimeSeconds,
            )
        }

        return SolanaLoadedPage(transactions = storedTransactions, nextPaginationToken = loaded.nextPaginationToken)
    }

    /** Where the loading of the list of [account] stands. A list that was never loaded is not started */
    suspend fun getLoadState(network: Network, address: String, account: String): SolanaLoadState {
        return dao.getLoadState(network.blockchainId(), address, account).toLoadState()
    }

    /**
     * Removes everything stored: the transactions and where the loading has come, of every wallet. Blocks the calling
     * thread, so it must not be called on the main thread.
     */
    fun clearAll() {
        database.clearAllTables()
    }

    /**
     * The mints of the tokens [address] sent itself: those it had less of after a transaction it signed. A token it got
     * and then sent on is no spam, even when the user has removed it from the app. Every transaction the wallet signed
     * names it, so the list of the wallet alone is enough for the answer to be whole. An NFT is no such token: the
     * report does not list it, so its history is not asked for.
     */
    suspend fun getSentMints(network: Network, address: String): Set<String> {
        return dao.getSignedTokenBalances(network.blockchainId(), address)
            .groupBy(SolanaTokenBalanceEntity::signature)
            .values
            .flatMapTo(linkedSetOf()) { balances -> balances.sentMintsOf(address) }
    }

    /** The whole stored history of the [query] */
    suspend fun getTransactions(query: SolanaHistoryQuery): List<SolanaTransaction> {
        val converter = query.toConverter()

        return database.withTransaction {
            converter.convert(readRows(query, fromSlot = FIRST_SLOT, toSlot = LAST_SLOT))
        }
    }

    /**
     * One window of the stored history of the [query], starting at [cursor] (`null` for the newest). A failure of the
     * database is thrown.
     *
     * @param limit how many slots with transactions the window covers: a slot comes whole, so a window holds the
     * transactions of those slots, not [limit] of them
     */
    suspend fun getTransactionsPage(
        query: SolanaHistoryQuery,
        cursor: SolanaHistoryCursor?,
        limit: Int,
    ): SolanaTransactionsPage {
        require(limit in 1 until Int.MAX_VALUE) { "A page covers at least one slot, but the limit is $limit" }
        val converter = query.toConverter()

        return database.withTransaction {
            val toSlot = cursor?.toSlot ?: LAST_SLOT
            // One slot more than the window tells whether there is a next page and where it starts
            val slots = dao.getSlots(
                blockchain = query.coin.network.blockchainId(),
                address = query.address,
                toSlot = toSlot,
                limit = limit + 1,
            )
            val windowStart = slots.take(limit).lastOrNull()

            SolanaTransactionsPage(
                transactions = if (windowStart == null) {
                    emptyList()
                } else {
                    converter.convert(readRows(query, fromSlot = windowStart, toSlot = toSlot))
                },
                nextCursor = slots.getOrNull(limit)?.let(::SolanaHistoryCursor),
            )
        }
    }

    private suspend fun store(rows: List<SolanaTxRows>) {
        dao.upsertTransactions(rows.map(SolanaTxRows::tx))
        dao.upsertAccounts(rows.flatMap(SolanaTxRows::accounts))
        dao.upsertInstructions(rows.flatMap(SolanaTxRows::instructions))
        dao.upsertTokenBalances(rows.flatMap(SolanaTxRows::tokenBalances))
    }

    private fun <T> Result<T>.getOrThrow(): T = when (this) {
        is Result.Success -> data
        is Result.Failure -> throw error
    }

    private fun Network.blockchainId(): String = toBlockchain().id

    private fun SolanaHistoryQuery.toConverter() = SolanaTransactionConverter(coinDecimals = coin.decimals)

    private suspend fun readRows(
        query: SolanaHistoryQuery,
        fromSlot: Long,
        toSlot: Long,
    ): SolanaTransactionConverter.Rows {
        val blockchain = query.coin.network.blockchainId()
        val address = query.address

        return SolanaTransactionConverter.Rows(
            transactions = dao.getTransactions(
                blockchain = blockchain,
                address = address,
                fromSlot = fromSlot,
                toSlot = toSlot,
            ),
            accounts = dao.getAccounts(
                blockchain = blockchain,
                address = address,
                fromSlot = fromSlot,
                toSlot = toSlot,
            ),
            instructions = dao.getInstructions(
                blockchain = blockchain,
                address = address,
                fromSlot = fromSlot,
                toSlot = toSlot,
            ),
            tokenBalances = dao.getTokenBalances(
                blockchain = blockchain,
                address = address,
                fromSlot = fromSlot,
                toSlot = toSlot,
            ),
        ).withoutForeignTokenTransactions(
            wallet = address,
            mints = query.tokens.mapTo(mutableSetOf()) { it.contractAddress } + query.sentMints,
        )
    }

    /**
     * Anybody can make up a token and send it to a wallet. A transaction that did nothing to [wallet] but change the
     * amount of tokens that are not in [mints] is no part of the history of the user and is dropped with all its parts.
     */
    private fun SolanaTransactionConverter.Rows.withoutForeignTokenTransactions(
        wallet: String,
        mints: Set<String>,
    ): SolanaTransactionConverter.Rows {
        val ownSignatures = accounts
            .filter { it.pubkey == wallet && it.isParty() }
            .mapTo(mutableSetOf(), SolanaAccountEntity::signature)
        val foreignSignatures = tokenBalances
            .filterNot { it.signature in ownSignatures }
            .groupBy(SolanaTokenBalanceEntity::signature)
            .filterValues { balances ->
                val changedMints = balances.tokenChangesOf(wallet).keys

                changedMints.isNotEmpty() && changedMints.none(mints::contains)
            }
            .keys
        if (foreignSignatures.isEmpty()) return this

        return SolanaTransactionConverter.Rows(
            transactions = transactions.filterNot { it.signature in foreignSignatures },
            accounts = accounts.filterNot { it.signature in foreignSignatures },
            instructions = instructions.filterNot { it.signature in foreignSignatures },
            tokenBalances = tokenBalances.filterNot { it.signature in foreignSignatures },
        )
    }

    private fun SolanaAccountEntity.isParty(): Boolean = isSigner == true || preBalance != postBalance

    private companion object {
        const val FIRST_SLOT = 0L
        const val LAST_SLOT = Long.MAX_VALUE
    }
}