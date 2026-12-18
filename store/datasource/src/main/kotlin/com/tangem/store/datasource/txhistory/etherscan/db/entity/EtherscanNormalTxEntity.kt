package com.tangem.store.datasource.txhistory.etherscan.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * A record of the explorer's `txlist` as it was sent. [confirmations] is what it was at the moment of loading: the block
 * is not read again, so it does not grow.
 *
 * A transaction is in the list once, so its key is [chainId], [address] and [hash]: a page loaded again overwrites the
 * records it holds. [address] is the address the list was asked for, not a party of the transaction: the same
 * transaction is in the lists of both its parties.
 */
@Entity(
    tableName = "etherscan_normal_tx",
    primaryKeys = ["chain_id", "address", "hash"],
    indices = [
        Index(value = ["chain_id", "address", "block_number"]),
    ],
)
data class EtherscanNormalTxEntity(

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

    @ColumnInfo(name = "hash")
    val hash: String,

    @ColumnInfo(name = "from_address")
    val fromAddress: String,

    /** Empty for the creation of a contract */
    @ColumnInfo(name = "to_address")
    val toAddress: String?,

    /** In the smallest unit of the coin */
    @ColumnInfo(name = "value")
    val value: String,

    /** The contract the transaction created, empty otherwise */
    @ColumnInfo(name = "contract_address")
    val contractAddress: String?,

    /** `"1"` when the transaction failed */
    @ColumnInfo(name = "is_error")
    val isError: String?,

    /** `"1"` when the transaction succeeded; empty before Byzantium */
    @ColumnInfo(name = "tx_receipt_status")
    val txReceiptStatus: String?,

    /** Blocks mined on top of the one with the transaction, as of loading; `"0"` right after it was mined */
    @ColumnInfo(name = "confirmations")
    val confirmations: String,

    @ColumnInfo(name = "gas_used")
    val gasUsed: String,

    @ColumnInfo(name = "gas_price")
    val gasPrice: String,

    /** The L1 data fee of an OP-stack chain, which comes on top of the gas */
    @ColumnInfo(name = "l1_fees_paid")
    val l1FeesPaid: String?,

    /** What zkSync reports as the exact fee */
    @ColumnInfo(name = "fee")
    val fee: String?,

    @ColumnInfo(name = "input")
    val input: String,

    @ColumnInfo(name = "method_id")
    val methodId: String?,

    @ColumnInfo(name = "function_name")
    val functionName: String?,
)