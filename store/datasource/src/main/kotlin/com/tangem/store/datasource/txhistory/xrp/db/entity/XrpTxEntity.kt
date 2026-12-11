package com.tangem.store.datasource.txhistory.xrp.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * A transaction of the XRP Ledger history of an account, as the node sent it. The ledger objects of the account that it
 * changed are in the table of their own, under the same key.
 *
 * A transaction is in the history once, so its key is [blockchain], [address] and [hash]: a page loaded again
 * overwrites the records it holds. The amounts are JSON, because an amount is a string of drops or an object of an
 * issued currency.
 */
@Entity(
    tableName = "xrp_tx",
    primaryKeys = ["blockchain", "address", "hash"],
    indices = [
        Index(value = ["blockchain", "address", "ledger_index"]),
    ],
)
data class XrpTxEntity(

    /** `Blockchain.id` of the chain */
    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address")
    val address: String,

    @ColumnInfo(name = "hash")
    val hash: String,

    /** The ledger of the transaction */
    @ColumnInfo(name = "ledger_index")
    val ledgerIndex: Long,

    /** The place of the transaction in its ledger */
    @ColumnInfo(name = "transaction_index")
    val transactionIndex: Int,

    /** Seconds since the Ripple Epoch, 2000-01-01 UTC; `null` when the node did not know it */
    @ColumnInfo(name = "date_ripple_seconds")
    val dateRippleSeconds: Long?,

    @ColumnInfo(name = "transaction_type")
    val transactionType: String?,

    /** The sender: it signs the transaction and pays its fee */
    @ColumnInfo(name = "account")
    val account: String,

    @ColumnInfo(name = "destination")
    val destination: String?,

    @ColumnInfo(name = "destination_tag")
    val destinationTag: Long?,

    @ColumnInfo(name = "source_tag")
    val sourceTag: Long?,

    /** In drops */
    @ColumnInfo(name = "fee_drops")
    val feeDrops: Long?,

    @ColumnInfo(name = "flags")
    val flags: Long?,

    @ColumnInfo(name = "sequence")
    val sequence: Long?,

    /** `tesSUCCESS`, or the code of what went wrong */
    @ColumnInfo(name = "result")
    val result: String?,

    @ColumnInfo(name = "is_validated")
    val isValidated: Boolean,

    @ColumnInfo(name = "amount")
    val amount: String?,

    @ColumnInfo(name = "send_max")
    val sendMax: String?,

    @ColumnInfo(name = "deliver_min")
    val deliverMin: String?,

    /** What a payment delivered, as the node reports it: the ledger's own field, else the one the server adds */
    @ColumnInfo(name = "delivered_amount")
    val deliveredAmount: String?,

    @ColumnInfo(name = "taker_gets")
    val takerGets: String?,

    @ColumnInfo(name = "taker_pays")
    val takerPays: String?,

    @ColumnInfo(name = "limit_amount")
    val limitAmount: String?,

    /** The `Batch` transaction this one is a part of */
    @ColumnInfo(name = "parent_batch_id")
    val parentBatchId: String?,
)