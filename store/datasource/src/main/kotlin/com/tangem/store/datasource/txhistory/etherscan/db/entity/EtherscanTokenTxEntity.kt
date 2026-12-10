package com.tangem.store.datasource.txhistory.etherscan.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * A record of the explorer's `tokentx` (ERC-20 transfers) as it was sent, without `confirmations`. The gas of the
 * transaction is left out: it is in the `txlist` record of the same transaction, and the fee counts once.
 *
 * A transfer has no key of its own in the response, and two identical ones can sit in one transaction, so it is keyed
 * by its [position] in its transaction. [address] is the address the list was asked for.
 */
@Entity(
    tableName = "etherscan_token_tx",
    primaryKeys = ["chain_id", "address", "hash", "position"],
    indices = [
        Index(value = ["chain_id", "address", "block_number"]),
    ],
)
data class EtherscanTokenTxEntity(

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

    @ColumnInfo(name = "to_address")
    val toAddress: String?,

    /** The contract of the token */
    @ColumnInfo(name = "contract_address")
    val contractAddress: String?,

    /** In the smallest unit of the token */
    @ColumnInfo(name = "value")
    val value: String,

    @ColumnInfo(name = "token_name")
    val tokenName: String?,

    @ColumnInfo(name = "token_symbol")
    val tokenSymbol: String?,

    @ColumnInfo(name = "token_decimal")
    val tokenDecimal: String?,

    /** The reputation of the token, not the success of the transaction: `"0"` unknown, `"1"` neutral, `"2"` unsafe */
    @ColumnInfo(name = "status_rep")
    val statusRep: String?,

    /** Etherscan answers `"deprecated"` here; zkSync sends the real input */
    @ColumnInfo(name = "input")
    val input: String,

    @ColumnInfo(name = "method_id")
    val methodId: String?,

    @ColumnInfo(name = "function_name")
    val functionName: String?,

    /** The place among the records of the same [hash] of this list, in the order the explorer sent them */
    @ColumnInfo(name = "position")
    val position: Int,
)