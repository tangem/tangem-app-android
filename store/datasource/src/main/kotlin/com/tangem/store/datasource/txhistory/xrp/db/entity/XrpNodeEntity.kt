package com.tangem.store.datasource.txhistory.xrp.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * A ledger object of the account that a transaction changed: the account itself (`AccountRoot`, the XRP balance), one
 * of its trust lines (`RippleState`, the balance of an issued currency) or one of its offers. The objects of other
 * accounts that the transaction changed are not stored, see the converter. The fields are JSON, as the node sent them,
 * because they differ for each [entryType].
 *
 * The key is the transaction and the [position] of the node in the list the node sent.
 */
@Entity(
    tableName = "xrp_node",
    primaryKeys = ["blockchain", "address", "hash", "position"],
)
data class XrpNodeEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address")
    val address: String,

    @ColumnInfo(name = "hash")
    val hash: String,

    @ColumnInfo(name = "position")
    val position: Int,

    /** `Created`, `Modified` or `Deleted` */
    @ColumnInfo(name = "kind")
    val kind: String,

    /** `AccountRoot`, `RippleState` or `Offer` */
    @ColumnInfo(name = "entry_type")
    val entryType: String,

    @ColumnInfo(name = "ledger_object_index")
    val ledgerObjectIndex: String?,

    /** The fields of a created object, JSON */
    @ColumnInfo(name = "new_fields")
    val newFields: String?,

    /** The fields a modified object had before, only those that changed, JSON */
    @ColumnInfo(name = "previous_fields")
    val previousFields: String?,

    /** The fields of a modified or a deleted object after the transaction, JSON */
    @ColumnInfo(name = "final_fields")
    val finalFields: String?,
)