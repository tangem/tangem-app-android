package com.tangem.store.datasource.txhistory.blockbook.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * An input of a transaction as BlockBook sent it. An Ethereum-like or Tron transaction has exactly one: its sender.
 * The transaction is in [BlockBookTxEntity] under the same [blockchain], [address] and [txid].
 */
@Entity(
    tableName = "blockbook_input",
    primaryKeys = ["blockchain", "address", "txid", "n"],
)
data class BlockBookInputEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "txid")
    val txid: String,

    /** The place of the input in its transaction */
    @ColumnInfo(name = "n")
    val n: Int,

    /** The addresses of the input, comma-separated: more than one for a bare multisig output, none for a coinbase */
    @ColumnInfo(name = "addresses")
    val addresses: String?,

    /** `false` for a script that is no address */
    @ColumnInfo(name = "is_address")
    val isAddress: Boolean?,

    /** The input is of the address the list was asked for */
    @ColumnInfo(name = "is_own")
    val isOwn: Boolean?,

    /** In the smallest unit of the coin; absent on Ethereum-like chains */
    @ColumnInfo(name = "value")
    val value: String?,

    /** The transaction whose output this input spends */
    @ColumnInfo(name = "previous_txid")
    val previousTxid: String?,

    @ColumnInfo(name = "previous_vout")
    val previousVout: Int?,

    @ColumnInfo(name = "sequence")
    val sequence: Long?,
)