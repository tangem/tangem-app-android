package com.tangem.domain.txhistory.models

import java.math.BigDecimal
import java.math.BigInteger

/**
 * A transaction of a Solana wallet as the node says it, put together from what was stored. A transaction is whole: the
 * accounts it names and what they held before and after, the instructions with the calls they made, the token
 * balances, the fee and the logs of the programs.
 *
 * Amounts of SOL are in whole SOL, `null` where the node sent none. The amounts inside the JSON of an instruction
 * ([Instruction.parsed]) are as the node sent them, in lamports and in the smallest unit of a token.
 *
 * @property signature the id of the transaction
 * @property slot the block of the transaction
 * @property transactionIndex the place of the transaction in its block
 * @property timestampMillis the time of the block, `null` when the node did not know it
 * @property version `legacy`, `0` or `1`
 * @property fee what the transaction paid, whoever paid it
 * @property error `null` when the transaction succeeded, else the error the node sent, as JSON
 * @property accounts the accounts of the transaction, in the order the instructions index them
 * @property instructions the top level instructions in the order they ran; the calls of each are in its
 * [Instruction.innerInstructions]
 * @property preTokenBalances what the token accounts held before the transaction
 * @property postTokenBalances what the token accounts held after the transaction
 * @property logMessages the log of the programs
 * @property rewards the rewards the node attached, as JSON, `null` when there are none
 */
@Suppress("LongParameterList")
data class SolanaTransaction(
    val signature: String,
    val slot: Long,
    val transactionIndex: Int,
    val timestampMillis: Long?,
    val version: String?,
    val fee: BigDecimal,
    val error: String?,
    val computeUnitsConsumed: Long?,
    val costUnits: Long?,
    val accounts: List<Account>,
    val instructions: List<Instruction>,
    val preTokenBalances: List<TokenBalance>,
    val postTokenBalances: List<TokenBalance>,
    val logMessages: List<String>,
    val rewards: String?,
) {

    /**
     * @property index the index the instructions and the token balances name the account by
     * @property source `transaction` for an account the message lists, `lookupTable` for one loaded from a lookup table
     */
    data class Account(
        val index: Int,
        val pubkey: String,
        val isSigner: Boolean?,
        val isWritable: Boolean?,
        val source: String?,
        val preBalance: BigDecimal?,
        val postBalance: BigDecimal?,
    )

    /**
     * An instruction. The node reads the instructions of the programs it knows: those have [program] and [parsed], and
     * no [accounts] and [data]; the rest are left as they are.
     *
     * @property program the name of the program the node read the instruction of
     * @property parsed what the node read, as JSON: an object with `type` and `info`, or a string for a memo
     * @property accounts the accounts an instruction the node did not read takes
     * @property data the data of an instruction the node did not read, base58
     * @property stackHeight how deep in the calls of programs the instruction is: 1 for a top level one
     * @property innerInstructions the instructions that programs called from this one, in the order they ran; empty on
     * a call itself
     */
    data class Instruction(
        val programId: String?,
        val program: String?,
        val parsed: String?,
        val accounts: List<String>,
        val data: String?,
        val stackHeight: Int?,
        val innerInstructions: List<Instruction>,
    )

    /**
     * What a token account held at one moment of the transaction.
     *
     * @property accountIndex the token account, as the index of an account of the transaction
     * @property owner the wallet the token account belongs to
     * @property programId the token program of the account: SPL Token or Token-2022
     * @property amount the raw amount, in the smallest unit of the token
     * @property uiAmount the amount the node shows, with the decimals: a Token-2022 mint may scale it, so it is not
     * always [amount] divided by the decimals
     */
    data class TokenBalance(
        val accountIndex: Int,
        val mint: String,
        val owner: String?,
        val programId: String?,
        val amount: BigInteger?,
        val decimals: Int?,
        val uiAmount: BigDecimal?,
    )
}