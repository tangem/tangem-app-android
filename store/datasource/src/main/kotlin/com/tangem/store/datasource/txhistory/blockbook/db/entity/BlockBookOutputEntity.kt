package com.tangem.store.datasource.txhistory.blockbook.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * An output of a transaction as BlockBook sent it. An Ethereum-like or Tron transaction has exactly one: its
 * recipient and the coin sent to it; a contract creation has no address.
 */
@Entity(
    tableName = "blockbook_output",
    primaryKeys = ["blockchain", "address", "txid", "n"],
)
data class BlockBookOutputEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "txid")
    val txid: String,

    @ColumnInfo(name = "n")
    val n: Int,

    /** The addresses of the output, comma-separated; none for a contract creation or an `OP_RETURN` script text */
    @ColumnInfo(name = "addresses")
    val addresses: String?,

    @ColumnInfo(name = "is_address")
    val isAddress: Boolean?,

    /** The output is of the address the list was asked for */
    @ColumnInfo(name = "is_own")
    val isOwn: Boolean?,

    /** In the smallest unit of the coin */
    @ColumnInfo(name = "value")
    val value: String?,

    @ColumnInfo(name = "is_spent")
    val isSpent: Boolean?,
)