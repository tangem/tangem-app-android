package com.tangem.store.datasource.txhistory.etherscan.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * How far the loading of one explorer list of an address has come, to go on with it after an interruption. A list that
 * was never asked has no row; the row is rewritten together with every page of the list.
 */
@Entity(
    tableName = "etherscan_load_state",
    primaryKeys = ["chain_id", "address", "stream"],
)
data class EtherscanLoadStateEntity(

    @ColumnInfo(name = "chain_id")
    val chainId: Long,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "stream")
    val stream: EtherscanStream,

    /** `endBlock` of the page to load next, `null` once the list [isCompleted] */
    @ColumnInfo(name = "next_end_block")
    val nextEndBlock: Long?,

    /** The list is loaded down to its oldest record */
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean,
)