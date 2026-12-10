package com.tangem.store.datasource.txhistory.solana.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * An account of a transaction, with the lamports it held before and after the transaction. The accounts of a
 * transaction come in the order the instructions and the balances index them, which is [position].
 */
@Entity(
    tableName = "solana_account",
    primaryKeys = ["blockchain", "address", "signature", "position"],
)
data class SolanaAccountEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address")
    val address: String,

    @ColumnInfo(name = "signature")
    val signature: String,

    /** The index of the account in the transaction */
    @ColumnInfo(name = "position")
    val position: Int,

    @ColumnInfo(name = "pubkey")
    val pubkey: String,

    @ColumnInfo(name = "is_signer")
    val isSigner: Boolean?,

    @ColumnInfo(name = "is_writable")
    val isWritable: Boolean?,

    /** `transaction` for an account the message lists, `lookupTable` for one loaded from an address lookup table */
    @ColumnInfo(name = "source")
    val source: String?,

    /** In lamports */
    @ColumnInfo(name = "pre_balance")
    val preBalance: Long?,

    /** In lamports */
    @ColumnInfo(name = "post_balance")
    val postBalance: Long?,
)