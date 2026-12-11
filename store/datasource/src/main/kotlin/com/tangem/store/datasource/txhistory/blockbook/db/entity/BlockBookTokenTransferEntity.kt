package com.tangem.store.datasource.txhistory.blockbook.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * A token transfer of a transaction as BlockBook sent it. BlockBook lists every transfer the transaction made, also
 * those between other addresses, and a spam transaction lists thousands of them, so only the transfers of the address
 * the list was asked for are stored.
 *
 * A transfer has no key of its own in the response, so it is keyed by its [position] among the transfers of its
 * transaction, as BlockBook sent them, the left out ones included.
 */
@Entity(
    tableName = "blockbook_token_transfer",
    primaryKeys = ["blockchain", "address", "txid", "position"],
)
data class BlockBookTokenTransferEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "txid")
    val txid: String,

    @ColumnInfo(name = "position")
    val position: Int,

    /** `ERC20`, `ERC721`, `ERC1155`, `TRC20` */
    @ColumnInfo(name = "standard")
    val standard: String?,

    @ColumnInfo(name = "from_address")
    val fromAddress: String,

    @ColumnInfo(name = "to_address")
    val toAddress: String,

    /** The contract of the token */
    @ColumnInfo(name = "contract_address")
    val contractAddress: String?,

    @ColumnInfo(name = "token_name")
    val tokenName: String?,

    @ColumnInfo(name = "token_symbol")
    val tokenSymbol: String?,

    @ColumnInfo(name = "token_decimals")
    val tokenDecimals: Int?,

    /** In the smallest unit of the token; absent for ERC-1155 */
    @ColumnInfo(name = "value")
    val value: String?,

    /** ERC-1155: the token ids and how many of each moved, as `id:value` pairs separated by commas */
    @ColumnInfo(name = "multi_token_values")
    val multiTokenValues: String?,
)