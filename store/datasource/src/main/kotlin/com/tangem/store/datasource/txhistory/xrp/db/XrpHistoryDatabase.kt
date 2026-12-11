package com.tangem.store.datasource.txhistory.xrp.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.tangem.store.datasource.txhistory.xrp.db.dao.XrpHistoryDao
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpLoadStateEntity
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpNodeEntity
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpTxEntity

/**
 * Raw XRP Ledger history of an account: the transactions with the ledger objects of the account that they changed, and
 * how far the loading of the list has come.
 *
 * Kept apart from [com.tangem.store.datasource.txhistory.db.TxHistoryDatabase] and from the other providers' ones on
 * purpose: when these tables have to be dropped, nothing else of the history goes with them.
 */
@Database(
    version = 1,
    entities = [
        XrpTxEntity::class,
        XrpNodeEntity::class,
        XrpLoadStateEntity::class,
    ],
)
abstract class XrpHistoryDatabase : RoomDatabase() {

    abstract fun xrpHistoryDao(): XrpHistoryDao
}