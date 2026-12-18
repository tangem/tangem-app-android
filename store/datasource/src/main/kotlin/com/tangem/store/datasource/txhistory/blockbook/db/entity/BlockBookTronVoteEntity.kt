package com.tangem.store.datasource.txhistory.blockbook.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/** A vote of a Tron transaction, from `chainExtraData.payload.votes`, keyed by its [position] in the transaction */
@Entity(
    tableName = "blockbook_tron_vote",
    primaryKeys = ["blockchain", "address", "txid", "position"],
)
data class BlockBookTronVoteEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address", collate = ColumnInfo.NOCASE)
    val address: String,

    @ColumnInfo(name = "txid")
    val txid: String,

    @ColumnInfo(name = "position")
    val position: Int,

    /** The validator voted for */
    @ColumnInfo(name = "validator_address")
    val validatorAddress: String?,

    @ColumnInfo(name = "vote_count")
    val voteCount: String?,
)