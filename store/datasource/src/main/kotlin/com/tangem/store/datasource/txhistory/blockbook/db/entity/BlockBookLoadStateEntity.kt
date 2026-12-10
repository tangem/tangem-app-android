package com.tangem.store.datasource.txhistory.blockbook.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * How far the loading of the BlockBook list of an address has come, to go on with it after an interruption. A list
 * that was never asked has no row; the row is rewritten together with every page of the list.
 */
@Entity(
    tableName = "blockbook_load_state",
    primaryKeys = ["blockchain", "address"],
)
data class BlockBookLoadStateEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    /** The page to load next, `null` once the list [isCompleted] */
    @ColumnInfo(name = "next_page")
    val nextPage: Int?,

    /** The list is loaded down to its oldest transaction */
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean,
)