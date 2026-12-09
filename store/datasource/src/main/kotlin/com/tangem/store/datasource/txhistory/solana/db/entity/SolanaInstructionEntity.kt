package com.tangem.store.datasource.txhistory.solana.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * An instruction of a transaction: a top level one, or one that a program called from another. The calls of top level
 * instruction `n` are the rows with `instruction_index = n` and `inner_index >= 0`, in the order they ran.
 */
@Entity(
    tableName = "solana_instruction",
    primaryKeys = ["blockchain", "address", "signature", "instruction_index", "inner_index"],
)
data class SolanaInstructionEntity(

    @ColumnInfo(name = "blockchain")
    val blockchain: String,

    @ColumnInfo(name = "address")
    val address: String,

    @ColumnInfo(name = "signature")
    val signature: String,

    /** The place of the top level instruction in the message; the same for the calls it made */
    @ColumnInfo(name = "instruction_index")
    val instructionIndex: Int,

    /** [TOP_LEVEL] for the top level instruction itself, else the place among the calls it made */
    @ColumnInfo(name = "inner_index")
    val innerIndex: Int,

    @ColumnInfo(name = "program_id")
    val programId: String?,

    /** The name of the program, set when the node read the instruction */
    @ColumnInfo(name = "program")
    val program: String?,

    /** What the node read: JSON, an object with `type` and `info`, or a string for a memo */
    @ColumnInfo(name = "parsed")
    val parsed: String?,

    /** The accounts an instruction the node did not read takes, comma-separated */
    @ColumnInfo(name = "accounts")
    val accounts: String?,

    /** The data of an instruction the node did not read, base58 */
    @ColumnInfo(name = "data")
    val data: String?,

    /** How deep in the calls of programs the instruction is: 1 for a top level one */
    @ColumnInfo(name = "stack_height")
    val stackHeight: Int?,
) {

    companion object {
        const val TOP_LEVEL = -1
    }
}