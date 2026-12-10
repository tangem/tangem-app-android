package com.tangem.store.datasource.txhistory.blockbook.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.tangem.store.datasource.txhistory.blockbook.db.dao.BlockBookHistoryDao
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInternalTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookLoadStateEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookOutputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTronVoteEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTxEntity

/**
 * Raw address history of the BlockBook family: the transactions of an address with their inputs, outputs, transfers and
 * votes, and how far the loading of the address has come.
 *
 * Kept apart from [com.tangem.store.datasource.txhistory.db.TxHistoryDatabase] and from the Etherscan one on purpose:
 * when these tables have to be dropped, nothing else of the history goes with them.
 */
@Database(
    version = 1,
    entities = [
        BlockBookTxEntity::class,
        BlockBookInputEntity::class,
        BlockBookOutputEntity::class,
        BlockBookTokenTransferEntity::class,
        BlockBookInternalTransferEntity::class,
        BlockBookTronVoteEntity::class,
        BlockBookLoadStateEntity::class,
    ],
)
abstract class BlockBookHistoryDatabase : RoomDatabase() {

    abstract fun blockBookHistoryDao(): BlockBookHistoryDao
}