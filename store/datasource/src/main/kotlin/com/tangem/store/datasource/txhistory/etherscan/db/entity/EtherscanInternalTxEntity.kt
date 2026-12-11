package com.tangem.store.datasource.txhistory.etherscan.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * A record of the explorer's `txlistinternal`, the coin that contracts moved, as it was sent. [address] is the address
 * the list was asked for.
 *
 * The record has no key of its own that every explorer gives, so it is keyed by its [position] in its transaction.
 */
@Entity(
    tableName = "etherscan_internal_tx",
    primaryKeys = ["chain_id", "address", "hash", "position"],
    indices = [
        Index(value = ["chain_id", "address", "block_number"]),
    ],
)
data class EtherscanInternalTxEntity(

    @ColumnInfo(name = "chain_id")
    val chainId: Long,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "block_number")
    val blockNumber: Long,

    @ColumnInfo(name = "transaction_index")
    val transactionIndex: Int?,

    @ColumnInfo(name = "timestamp_seconds")
    val timestampSeconds: Long,

    /** The transaction the call belongs to: `hash` of Etherscan, `transactionHash` of Blockscout */
    @ColumnInfo(name = "hash")
    val hash: String,

    @ColumnInfo(name = "from_address")
    val fromAddress: String,

    @ColumnInfo(name = "to_address")
    val toAddress: String?,

    /** In the smallest unit of the coin */
    @ColumnInfo(name = "value")
    val value: String,

    @ColumnInfo(name = "type")
    val type: String,

    /** Blockscout names the kind of a call here, where Etherscan has only [type] */
    @ColumnInfo(name = "call_type")
    val callType: String?,

    /** `"1"` when the call failed */
    @ColumnInfo(name = "is_error")
    val isError: String?,

    /** The place of the call in the trace of its transaction, Etherscan only */
    @ColumnInfo(name = "trace_id")
    val traceId: String?,

    /** The place of the call in its transaction, Blockscout only */
    @ColumnInfo(name = "call_index")
    val callIndex: String?,

    /** The place among the records of the same [hash] of this list, in the order the explorer sent them */
    @ColumnInfo(name = "position")
    val position: Int,
)