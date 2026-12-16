package com.tangem.store.datasource.txhistory

import androidx.room.ColumnInfo

/**
 * A stored transfer of a token that names the address of the history as its sender.
 *
 * @property methodId the selector of the method the transaction called, as the provider sent it
 * @property isSigned the address signed the transaction. Without it the sender is only what the contract of the token
 * says, and a made-up token says what it likes
 */
data class SentTokenTransfer(

    @ColumnInfo(name = "hash")
    val hash: String,

    @ColumnInfo(name = "contract_address")
    val contractAddress: String,

    @ColumnInfo(name = "to_address")
    val toAddress: String?,

    @ColumnInfo(name = "method_id")
    val methodId: String?,

    @ColumnInfo(name = "is_signed")
    val isSigned: Boolean,
)