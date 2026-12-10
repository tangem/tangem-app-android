package com.tangem.store.datasource.txhistory.blockbook.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInternalTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookLoadStateEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookOutputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTronVoteEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTxEntity

/**
 * The BlockBook list of an address on a chain. A record is stored under the key of its table, so a page loaded again
 * overwrites the records it holds. A block range is inclusive at both ends, and the parts of a transaction (inputs,
 * outputs, transfers, votes) are read for the transactions of that range.
 */
@Dao
interface BlockBookHistoryDao {

    @Upsert
    suspend fun upsertTransactions(items: List<BlockBookTxEntity>)

    @Upsert
    suspend fun upsertInputs(items: List<BlockBookInputEntity>)

    @Upsert
    suspend fun upsertOutputs(items: List<BlockBookOutputEntity>)

    @Upsert
    suspend fun upsertTokenTransfers(items: List<BlockBookTokenTransferEntity>)

    @Upsert
    suspend fun upsertInternalTransfers(items: List<BlockBookInternalTransferEntity>)

    @Upsert
    suspend fun upsertTronVotes(items: List<BlockBookTronVoteEntity>)

    @Upsert
    suspend fun upsertLoadState(state: BlockBookLoadStateEntity)

    @Query("SELECT * FROM blockbook_load_state WHERE blockchain = :blockchain AND address = :address")
    suspend fun getLoadState(blockchain: String, address: String): BlockBookLoadStateEntity?

    @Query(
        """
        SELECT * FROM blockbook_tx
        WHERE blockchain = :blockchain
          AND address = :address
          AND block_height BETWEEN :fromBlock AND :toBlock
        ORDER BY block_height DESC, list_position ASC, txid ASC
        """,
    )
    suspend fun getTransactions(
        blockchain: String,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<BlockBookTxEntity>

    @Query(
        """
        SELECT * FROM blockbook_input
        WHERE blockchain = :blockchain
          AND address = :address
          AND txid IN (
            SELECT txid FROM blockbook_tx
            WHERE blockchain = :blockchain AND address = :address AND block_height BETWEEN :fromBlock AND :toBlock
          )
        ORDER BY txid ASC, n ASC
        """,
    )
    suspend fun getInputs(
        blockchain: String,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<BlockBookInputEntity>

    @Query(
        """
        SELECT * FROM blockbook_output
        WHERE blockchain = :blockchain
          AND address = :address
          AND txid IN (
            SELECT txid FROM blockbook_tx
            WHERE blockchain = :blockchain AND address = :address AND block_height BETWEEN :fromBlock AND :toBlock
          )
        ORDER BY txid ASC, n ASC
        """,
    )
    suspend fun getOutputs(
        blockchain: String,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<BlockBookOutputEntity>

    @Query(
        """
        SELECT * FROM blockbook_token_transfer
        WHERE blockchain = :blockchain
          AND address = :address
          AND txid IN (
            SELECT txid FROM blockbook_tx
            WHERE blockchain = :blockchain AND address = :address AND block_height BETWEEN :fromBlock AND :toBlock
          )
        ORDER BY txid ASC, position ASC
        """,
    )
    suspend fun getTokenTransfers(
        blockchain: String,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<BlockBookTokenTransferEntity>

    @Query(
        """
        SELECT * FROM blockbook_internal_transfer
        WHERE blockchain = :blockchain
          AND address = :address
          AND txid IN (
            SELECT txid FROM blockbook_tx
            WHERE blockchain = :blockchain AND address = :address AND block_height BETWEEN :fromBlock AND :toBlock
          )
        ORDER BY txid ASC, position ASC
        """,
    )
    suspend fun getInternalTransfers(
        blockchain: String,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<BlockBookInternalTransferEntity>

    @Query(
        """
        SELECT * FROM blockbook_tron_vote
        WHERE blockchain = :blockchain
          AND address = :address
          AND txid IN (
            SELECT txid FROM blockbook_tx
            WHERE blockchain = :blockchain AND address = :address AND block_height BETWEEN :fromBlock AND :toBlock
          )
        ORDER BY txid ASC, position ASC
        """,
    )
    suspend fun getTronVotes(
        blockchain: String,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<BlockBookTronVoteEntity>

    /**
     * The next [limit] blocks, newest first, that have a transaction at or below [toBlock]. The lowest of them is where
     * a chunk of [limit] blocks ends: read the transactions between it and [toBlock].
     */
    @Query(
        """
        SELECT DISTINCT block_height FROM blockbook_tx
        WHERE blockchain = :blockchain AND address = :address AND block_height <= :toBlock
        ORDER BY block_height DESC
        LIMIT :limit
        """,
    )
    suspend fun getBlockHeights(blockchain: String, address: String, toBlock: Long, limit: Int): List<Long>
}