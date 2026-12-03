package com.tangem.store.datasource.txhistory.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EarnVaultTransactionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<EarnVaultTransactionEntity>)

    /**
     * Rows submitted from [fromSubmittedAtMillis] on, plus every row with a settlement: a queued withdrawal settles
     * days after its submission, so its settlement can be in the loaded page while its submission is not.
     */
    @Query(
        """
        SELECT *
        FROM earn_vault_transaction
        WHERE user_wallet_id = :userWalletId
          AND network_id = :networkId
          AND address = :address
          AND (submitted_at >= :fromSubmittedAtMillis OR settlement_tx_hash IS NOT NULL)
        ORDER BY submitted_at DESC, id
        """,
    )
    fun observe(
        userWalletId: String,
        networkId: String,
        address: String,
        fromSubmittedAtMillis: Long,
    ): Flow<List<EarnVaultTransactionEntity>>

    @Query("SELECT id FROM earn_vault_transaction WHERE user_wallet_id = :userWalletId AND id IN (:ids)")
    suspend fun existingIds(userWalletId: String, ids: List<String>): List<String>

    @Query(
        """
        SELECT id
        FROM earn_vault_transaction
        WHERE user_wallet_id = :userWalletId
          AND network_id = :networkId
          AND address = :address
          AND status IN (:statuses)
        """,
    )
    suspend fun openIds(userWalletId: String, networkId: String, address: String, statuses: List<String>): List<String>

    @Query("DELETE FROM earn_vault_transaction WHERE user_wallet_id IN (:userWalletIds)")
    suspend fun delete(userWalletIds: List<String>)
}