package com.tangem.store.datasource.txhistory.solana.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * What a token account held before ([isPost] `false`) or after ([isPost] `true`) the transaction. An account that the

 */
@Entity(
    tableName = "solana_token_balance",
    primaryKeys = ["blockchain", "address", "signature", "is_post", "account_index"],
)
data class SolanaTokenBalanceEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address")
    val address: String,

    @ColumnInfo(name = "signature")
    val signature: String,

    @ColumnInfo(name = "is_post")
    val isPost: Boolean,

    /** The token account, as the index of an account of the transaction */
    @ColumnInfo(name = "account_index")
    val accountIndex: Int,

    @ColumnInfo(name = "mint")
    val mint: String,

    /** The wallet the token account belongs to */
    @ColumnInfo(name = "owner")
    val owner: String?,

    /** The token program of the account: SPL Token or Token-2022 */
    @ColumnInfo(name = "program_id")
    val programId: String?,

    /** The raw amount, in the smallest unit of the token */
    @ColumnInfo(name = "amount")
    val amount: String?,

    @ColumnInfo(name = "decimals")
    val decimals: Int?,

    /** The amount the node shows, with the decimals: a Token-2022 mint may scale it */
    @ColumnInfo(name = "ui_amount_string")
    val uiAmountString: String?,
)