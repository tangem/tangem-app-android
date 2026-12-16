package com.tangem.store.datasource.txhistory.solana.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaAccountEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaInstructionEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaLoadStateEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTxEntity

/**
 * The Solana history of a wallet. A record is stored under the key of its table, so a page loaded again overwrites the
 * records it holds. A slot range is inclusive at both ends, and the parts of a transaction (accounts, instructions,
 * token balances) are read for the transactions of that range.
 */
@Dao
interface SolanaHistoryDao {

    @Upsert
    suspend fun upsertTransactions(items: List<SolanaTxEntity>)

    @Upsert
    suspend fun upsertAccounts(items: List<SolanaAccountEntity>)

    @Upsert
    suspend fun upsertInstructions(items: List<SolanaInstructionEntity>)

    @Upsert
    suspend fun upsertTokenBalances(items: List<SolanaTokenBalanceEntity>)

    @Upsert
    suspend fun upsertLoadState(state: SolanaLoadStateEntity)

    @Query(
        """
        SELECT * FROM solana_load_state
        WHERE blockchain = :blockchain AND address = :address AND source_account = :sourceAccount
        """,
    )
    suspend fun getLoadState(blockchain: String, address: String, sourceAccount: String): SolanaLoadStateEntity?

    @Query(
        """
        SELECT * FROM solana_tx
        WHERE blockchain = :blockchain
          AND address = :address
          AND slot BETWEEN :fromSlot AND :toSlot
        ORDER BY slot DESC, transaction_index DESC, signature ASC
        """,
    )
    suspend fun getTransactions(
        blockchain: String,
        address: String,
        fromSlot: Long,
        toSlot: Long,
    ): List<SolanaTxEntity>

    @Query(
        """
        SELECT * FROM solana_account
        WHERE blockchain = :blockchain
          AND address = :address
          AND signature IN (
            SELECT signature FROM solana_tx
            WHERE blockchain = :blockchain AND address = :address AND slot BETWEEN :fromSlot AND :toSlot
          )
        ORDER BY signature ASC, position ASC
        """,
    )
    suspend fun getAccounts(
        blockchain: String,
        address: String,
        fromSlot: Long,
        toSlot: Long,
    ): List<SolanaAccountEntity>

    @Query(
        """
        SELECT * FROM solana_instruction
        WHERE blockchain = :blockchain
          AND address = :address
          AND signature IN (
            SELECT signature FROM solana_tx
            WHERE blockchain = :blockchain AND address = :address AND slot BETWEEN :fromSlot AND :toSlot
          )
        ORDER BY signature ASC, instruction_index ASC, inner_index ASC
        """,
    )
    suspend fun getInstructions(
        blockchain: String,
        address: String,
        fromSlot: Long,
        toSlot: Long,
    ): List<SolanaInstructionEntity>

    @Query(
        """
        SELECT * FROM solana_token_balance
        WHERE blockchain = :blockchain
          AND address = :address
          AND signature IN (
            SELECT signature FROM solana_tx
            WHERE blockchain = :blockchain AND address = :address AND slot BETWEEN :fromSlot AND :toSlot
          )
        ORDER BY signature ASC, is_post ASC, account_index ASC
        """,
    )
    suspend fun getTokenBalances(
        blockchain: String,
        address: String,
        fromSlot: Long,
        toSlot: Long,
    ): List<SolanaTokenBalanceEntity>

    /** What the token accounts of the wallet [address] held before and after every transaction that [address] signed */
    @Query(
        """
        SELECT * FROM solana_token_balance
        WHERE blockchain = :blockchain
          AND address = :address
          AND owner = :address
          AND signature IN (
            SELECT signature FROM solana_account
            WHERE blockchain = :blockchain AND address = :address AND pubkey = :address AND is_signer = 1
          )
        ORDER BY signature ASC, is_post ASC, account_index ASC
        """,
    )
    suspend fun getSignedTokenBalances(blockchain: String, address: String): List<SolanaTokenBalanceEntity>

    /**
     * The next [limit] slots, newest first, that have a transaction at or below [toSlot]. The lowest of them is where a
     * chunk of [limit] slots ends: read the transactions between it and [toSlot].
     */
    @Query(
        """
        SELECT DISTINCT slot FROM solana_tx
        WHERE blockchain = :blockchain AND address = :address AND slot <= :toSlot
        ORDER BY slot DESC
        LIMIT :limit
        """,
    )
    suspend fun getSlots(blockchain: String, address: String, toSlot: Long, limit: Int): List<Long>
}