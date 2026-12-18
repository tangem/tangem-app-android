package com.tangem.store.datasource.txhistory.xrp.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpLoadStateEntity
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpNodeEntity
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpTxEntity

/**
 * The XRP Ledger history of an account. A record is stored under the key of its table, so a page loaded again
 * overwrites the records it holds. A ledger range is inclusive at both ends, and the ledger objects of a transaction
 * are read for the transactions of that range.
 */
@Dao
interface XrpHistoryDao {

    @Upsert
    suspend fun upsertTransactions(items: List<XrpTxEntity>)

    @Upsert
    suspend fun upsertNodes(items: List<XrpNodeEntity>)

    @Upsert
    suspend fun upsertLoadState(state: XrpLoadStateEntity)

    @Query("SELECT * FROM xrp_load_state WHERE blockchain = :blockchain AND address = :address")
    suspend fun getLoadState(blockchain: String, address: String): XrpLoadStateEntity?

    @Query(
        """
        SELECT * FROM xrp_tx
        WHERE blockchain = :blockchain
          AND address = :address
          AND ledger_index BETWEEN :fromLedger AND :toLedger
        ORDER BY ledger_index DESC, transaction_index DESC, hash ASC
        """,
    )
    suspend fun getTransactions(
        blockchain: String,
        address: String,
        fromLedger: Long,
        toLedger: Long,
    ): List<XrpTxEntity>

    @Query(
        """
        SELECT * FROM xrp_node
        WHERE blockchain = :blockchain
          AND address = :address
          AND hash IN (
            SELECT hash FROM xrp_tx
            WHERE blockchain = :blockchain AND address = :address AND ledger_index BETWEEN :fromLedger AND :toLedger
          )
        ORDER BY hash ASC, position ASC
        """,
    )
    suspend fun getNodes(blockchain: String, address: String, fromLedger: Long, toLedger: Long): List<XrpNodeEntity>

    /**
     * The next [limit] ledgers, newest first, that have a transaction at or below [toLedger]. The lowest of them is
     * where a chunk of [limit] ledgers ends: read the transactions between it and [toLedger].
     */
    @Query(
        """
        SELECT DISTINCT ledger_index FROM xrp_tx
        WHERE blockchain = :blockchain AND address = :address AND ledger_index <= :toLedger
        ORDER BY ledger_index DESC
        LIMIT :limit
        """,
    )
    suspend fun getLedgers(blockchain: String, address: String, toLedger: Long, limit: Int): List<Long>
}