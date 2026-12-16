package com.tangem.store.datasource.txhistory.blockbook.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.tangem.store.datasource.txhistory.SentTokenTransfer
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

    /**
     * Every transfer of an amount that names [address] as its sender, whatever the token. [address] signed the
     * transaction when it is its input: an Ethereum-like or Tron transaction has exactly one, its sender.
     */
    @Query(
        """
        SELECT transfer.txid AS hash, transfer.contract_address, transfer.to_address, tx.method_id,
          transfer.txid IN (
            SELECT txid FROM blockbook_input
            WHERE blockchain = :blockchain AND address = :address AND addresses = :address COLLATE NOCASE
          ) AS is_signed
        FROM blockbook_token_transfer AS transfer
        INNER JOIN blockbook_tx AS tx
          ON tx.blockchain = transfer.blockchain AND tx.address = transfer.address AND tx.txid = transfer.txid
        WHERE transfer.blockchain = :blockchain
          AND transfer.address = :address
          AND transfer.from_address = :address COLLATE NOCASE
          AND transfer.contract_address <> ''
          AND transfer.value NOT IN ('', '0')
        """,
    )
    suspend fun getSentTokenTransfers(blockchain: String, address: String): List<SentTokenTransfer>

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