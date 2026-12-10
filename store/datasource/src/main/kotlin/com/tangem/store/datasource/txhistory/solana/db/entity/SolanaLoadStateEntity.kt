package com.tangem.store.datasource.txhistory.solana.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * How far the loading of one account list has come, to go on with it after an interruption. The history of a wallet
 * is the lists of the wallet and of each of its token accounts, so the state is kept for each of them. A list that was
 * never asked has no row; the row is rewritten together with every page of the list.
 */
@Entity(
    tableName = "solana_load_state",
    primaryKeys = ["blockchain", "address", "source_account"],
)
data class SolanaLoadStateEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    /** The wallet the history is loaded for */
    @ColumnInfo(name = "address")
    val address: String,

    /** The account the node was asked about: the wallet itself or one of its token accounts */
    @ColumnInfo(name = "source_account")
    val sourceAccount: String,

    /** The token of the page to load next, `null` once the list [isCompleted] */
    @ColumnInfo(name = "next_pagination_token")
    val nextPaginationToken: String?,

    /** The list is loaded down to its oldest transaction */
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean,
)