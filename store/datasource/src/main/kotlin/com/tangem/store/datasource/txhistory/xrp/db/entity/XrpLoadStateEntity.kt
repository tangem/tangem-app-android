package com.tangem.store.datasource.txhistory.xrp.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * How far the loading of the list of an account has come, to go on with it after an interruption. A list that was
 * never asked has no row; the row is rewritten together with every page of the list.
 */
@Entity(
    tableName = "xrp_load_state",
    primaryKeys = ["blockchain", "address"],
)
data class XrpLoadStateEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address")
    val address: String,

    /** The marker of the page to load next, `null` once the list [isCompleted] */
    @ColumnInfo(name = "next_marker")
    val nextMarker: String?,

    /** The list is loaded down to its oldest transaction */
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean,
)