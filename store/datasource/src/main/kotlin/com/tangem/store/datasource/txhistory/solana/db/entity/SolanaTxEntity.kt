package com.tangem.store.datasource.txhistory.solana.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * A transaction of the Solana history of a wallet, as the node sent it. Its accounts, instructions and token balances
 * are in the tables of their own, under the same key.
 *
 * A transaction is in the history once, so its key is [blockchain], [address] and [signature]: a page loaded again
 * overwrites the records it holds. [address] is the wallet the history was loaded for, not the account the node was
 * asked about: the transaction is the same when it comes from the wallet and from one of its token accounts.
 */
@Entity(
    tableName = "solana_tx",
    primaryKeys = ["blockchain", "address", "signature"],
    indices = [
        Index(value = ["blockchain", "address", "slot"]),
    ],
)
data class SolanaTxEntity(

    /** `Blockchain.id` of the chain */
    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address")
    val address: String,

    /** The first signature of the transaction: its id */
    @ColumnInfo(name = "signature")
    val signature: String,

    /** The block of the transaction */
    @ColumnInfo(name = "slot")
    val slot: Long,

    /** The place of the transaction in its block */
    @ColumnInfo(name = "transaction_index")
    val transactionIndex: Int,

    /** Unix time of the block, `null` when the node does not know it */
    @ColumnInfo(name = "block_time_seconds")
    val blockTimeSeconds: Long?,

    /** `legacy`, `0` or `1` */
    @ColumnInfo(name = "version")
    val version: String?,

    /** In lamports */
    @ColumnInfo(name = "fee")
    val fee: Long,

    /** `null` when the transaction succeeded, else the error as the node sent it, JSON */
    @ColumnInfo(name = "err")
    val err: String?,

    @ColumnInfo(name = "compute_units_consumed")
    val computeUnitsConsumed: Long?,

    @ColumnInfo(name = "cost_units")
    val costUnits: Long?,

    /** The log of the programs, a JSON array of the lines */
    @ColumnInfo(name = "log_messages")
    val logMessages: String?,

    /** Rewards of the transaction as the node sent them, JSON; `null` when there are none */
    @ColumnInfo(name = "rewards")
    val rewards: String?,
)