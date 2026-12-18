package com.tangem.store.datasource.txhistory.blockbook.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * Coin that a contract moved during a transaction, as BlockBook sent it in `ethereumSpecific.internalTransfers`. Only
 * the transfers of the address the list was asked for are stored, keyed by their [position] among the transfers of
 * their transaction, the left out ones included.
 */
@Entity(
    tableName = "blockbook_internal_transfer",
    primaryKeys = ["blockchain", "address", "txid", "position"],
)
data class BlockBookInternalTransferEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "txid")
    val txid: String,

    @ColumnInfo(name = "position")
    val position: Int,

    /** `0` call, `1` create, `2` selfdestruct */
    @ColumnInfo(name = "type")
    val type: Int,

    @ColumnInfo(name = "from_address")
    val fromAddress: String,

    @ColumnInfo(name = "to_address")
    val toAddress: String,

    /** In the smallest unit of the coin */
    @ColumnInfo(name = "value")
    val value: String?,
)