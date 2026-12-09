package com.tangem.store.datasource.txhistory.solana.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.tangem.store.datasource.txhistory.solana.db.dao.SolanaHistoryDao
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaAccountEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaInstructionEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaLoadStateEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTxEntity

/**
 * Raw Solana history of a wallet: the transactions with their accounts, instructions and token balances, and how far
 * the loading of each account list has come.
 *
 * Kept apart from [com.tangem.store.datasource.txhistory.db.TxHistoryDatabase] and from the Etherscan and BlockBook ones
 * on purpose: when these tables have to be dropped, nothing else of the history goes with them.
 */
@Database(
    version = 1,
    entities = [
        SolanaTxEntity::class,
        SolanaAccountEntity::class,
        SolanaInstructionEntity::class,
        SolanaTokenBalanceEntity::class,
        SolanaLoadStateEntity::class,
    ],
)
abstract class SolanaHistoryDatabase : RoomDatabase() {

    abstract fun solanaHistoryDao(): SolanaHistoryDao
}