package com.tangem.store.datasource.txhistory.etherscan.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.tangem.store.datasource.txhistory.etherscan.db.dao.EtherscanHistoryDao
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanLoadStateEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity

/**
 * Raw address history of the Etherscan family, one table per explorer list, and how far the loading of each list has
 * come.
 *
 * Kept apart from [com.tangem.store.datasource.txhistory.db.TxHistoryDatabase] on purpose: when these tables have to
 * be dropped, nothing else of the history goes with them.
 */
@Database(
    version = 1,
    entities = [
        EtherscanNormalTxEntity::class,
        EtherscanTokenTxEntity::class,
        EtherscanInternalTxEntity::class,
        EtherscanLoadStateEntity::class,
    ],
)
abstract class EtherscanHistoryDatabase : RoomDatabase() {

    abstract fun etherscanHistoryDao(): EtherscanHistoryDao
}