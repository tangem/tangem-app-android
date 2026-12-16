package com.tangem.store.datasource.txhistory.etherscan.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.tangem.store.datasource.txhistory.SentTokenTransfer
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanLoadStateEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity

/**
 * The three explorer lists of an address on a chain. A record is stored under the key of its table, so a page loaded
 * again overwrites the records it holds. A block range is inclusive at both ends.
 */
@Dao
interface EtherscanHistoryDao {

    @Upsert
    suspend fun upsertNormalTxs(items: List<EtherscanNormalTxEntity>)

    @Upsert
    suspend fun upsertTokenTxs(items: List<EtherscanTokenTxEntity>)

    @Upsert
    suspend fun upsertInternalTxs(items: List<EtherscanInternalTxEntity>)

    @Upsert
    suspend fun upsertLoadState(state: EtherscanLoadStateEntity)

    /** The lists of [address] that were ever asked, one row each */
    @Query("SELECT * FROM etherscan_load_state WHERE chain_id = :chainId AND address = :address")
    suspend fun getLoadStates(chainId: Long, address: String): List<EtherscanLoadStateEntity>

    @Query(
        """
        SELECT * FROM etherscan_normal_tx
        WHERE chain_id = :chainId
          AND address = :address
          AND block_number BETWEEN :fromBlock AND :toBlock
        ORDER BY block_number DESC, transaction_index DESC, hash ASC
        """,
    )
    suspend fun getNormalTxs(
        chainId: Long,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<EtherscanNormalTxEntity>

    /**
     * The transfers of a transaction that stays: an amount of one of the tokens in [contractAddresses] (in any letter
     * case) moved in it, or the `txlist` or `txlistinternal` list has a record of it in the range. Of such a
     * transaction every transfer is read, whatever its token; a transaction with nothing but the transfers of other
     * tokens is not.
     *
     * A transfer of zero does not count: anybody can make one of a real token in the name of any address, and spam
     * does so next to the transfer of its made-up token.
     */
    @Query(
        """
        WITH kept(hash) AS (
          SELECT hash FROM etherscan_normal_tx
          WHERE chain_id = :chainId AND address = :address AND block_number BETWEEN :fromBlock AND :toBlock
          UNION
          SELECT hash FROM etherscan_internal_tx
          WHERE chain_id = :chainId AND address = :address AND block_number BETWEEN :fromBlock AND :toBlock
          UNION
          SELECT hash FROM etherscan_token_tx
          WHERE chain_id = :chainId AND address = :address AND block_number BETWEEN :fromBlock AND :toBlock
            AND contract_address COLLATE NOCASE IN (:contractAddresses)
            AND value NOT IN ('', '0')
        )
        SELECT * FROM etherscan_token_tx
        WHERE chain_id = :chainId
          AND address = :address
          AND block_number BETWEEN :fromBlock AND :toBlock
          AND hash COLLATE NOCASE IN (SELECT hash FROM kept)
        ORDER BY block_number DESC, transaction_index DESC, hash ASC, position ASC
        """,
    )
    suspend fun getTokenTxs(
        chainId: Long,
        address: String,
        contractAddresses: Collection<String>,
        fromBlock: Long,
        toBlock: Long,
    ): List<EtherscanTokenTxEntity>

    /**
     * Every transfer of an amount that names [address] as its sender, whatever the token. [address] signed the
     * transaction when the `txlist` list has a record of it with [address] as the sender.
     */
    @Query(
        """
        SELECT hash, contract_address, to_address, method_id,
          hash COLLATE NOCASE IN (
            SELECT hash FROM etherscan_normal_tx
            WHERE chain_id = :chainId AND address = :address AND from_address = :address COLLATE NOCASE
          ) AS is_signed
        FROM etherscan_token_tx
        WHERE chain_id = :chainId
          AND address = :address
          AND from_address = :address COLLATE NOCASE
          AND contract_address <> ''
          AND value NOT IN ('', '0')
        """,
    )
    suspend fun getSentTokenTransfers(chainId: Long, address: String): List<SentTokenTransfer>

    @Query(
        """
        SELECT * FROM etherscan_internal_tx
        WHERE chain_id = :chainId
          AND address = :address
          AND block_number BETWEEN :fromBlock AND :toBlock
        ORDER BY block_number DESC, transaction_index DESC, hash ASC, position ASC
        """,
    )
    suspend fun getInternalTxs(
        chainId: Long,
        address: String,
        fromBlock: Long,
        toBlock: Long,
    ): List<EtherscanInternalTxEntity>

    /**
     * The next [limit] blocks, newest first, in which any of the three lists has a record at or below [toBlock]; the
     * token list counts only the amounts of the tokens in [contractAddresses]. A transfer of another token in a
     * transaction that stays shares the block with that transaction's other record, so it needs no block of its own.
     * The lowest of them is where a chunk of [limit] blocks ends: read the records of the three lists between it and
     * [toBlock].
     */
    @Query(
        """
        SELECT block_number FROM (
            SELECT * FROM (
                SELECT DISTINCT block_number FROM etherscan_normal_tx
                WHERE chain_id = :chainId AND address = :address AND block_number <= :toBlock
                ORDER BY block_number DESC LIMIT :limit
            )
            UNION
            SELECT * FROM (
                SELECT DISTINCT block_number FROM etherscan_token_tx
                WHERE chain_id = :chainId AND address = :address AND block_number <= :toBlock
                  AND contract_address COLLATE NOCASE IN (:contractAddresses)
                  AND value NOT IN ('', '0')
                ORDER BY block_number DESC LIMIT :limit
            )
            UNION
            SELECT * FROM (
                SELECT DISTINCT block_number FROM etherscan_internal_tx
                WHERE chain_id = :chainId AND address = :address AND block_number <= :toBlock
                ORDER BY block_number DESC LIMIT :limit
            )
        )
        ORDER BY block_number DESC
        LIMIT :limit
        """,
    )
    suspend fun getBlockNumbers(
        chainId: Long,
        address: String,
        contractAddresses: Collection<String>,
        toBlock: Long,
        limit: Int,
    ): List<Long>
}