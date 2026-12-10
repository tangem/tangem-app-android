package com.tangem.data.txhistory.solana.converter

import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaAccountEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaInstructionEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTokenBalanceEntity
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaTxEntity
import com.tangem.utils.converter.Converter
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/**
 * Puts the rows of a transaction together into a [SolanaTransaction], newest first: by slot, and inside a slot by the
 * place in the block.
 *
 * @param coinDecimals decimals of SOL: lamports are read as SOL with them
 */
internal class SolanaTransactionConverter(
    private val coinDecimals: Int,
) : Converter<SolanaTransactionConverter.Rows, List<SolanaTransaction>> {

    data class Rows(
        val transactions: List<SolanaTxEntity>,
        val accounts: List<SolanaAccountEntity>,
        val instructions: List<SolanaInstructionEntity>,
        val tokenBalances: List<SolanaTokenBalanceEntity>,
    )

    override fun convert(value: Rows): List<SolanaTransaction> {
        val accounts = value.accounts.groupBy { it.signature }
        val instructions = value.instructions.groupBy { it.signature }
        val tokenBalances = value.tokenBalances.groupBy { it.signature }

        val ordered = value.transactions.sortedWith(
            compareByDescending<SolanaTxEntity> { it.slot }
                .thenByDescending { it.transactionIndex }
                .thenBy { it.signature },
        )

        return ordered.map { tx ->
            val balances = tokenBalances[tx.signature].orEmpty().sortedBy { it.accountIndex }

            SolanaTransaction(
                signature = tx.signature,
                slot = tx.slot,
                transactionIndex = tx.transactionIndex,
                timestampMillis = tx.blockTimeSeconds?.let(TimeUnit.SECONDS::toMillis),
                version = tx.version,
                fee = tx.fee.toSol(),
                error = tx.err,
                computeUnitsConsumed = tx.computeUnitsConsumed,
                costUnits = tx.costUnits,
                accounts = accounts[tx.signature].orEmpty().sortedBy { it.position }.map { it.toAccount() },
                instructions = instructions[tx.signature].orEmpty().toInstructions(),
                preTokenBalances = balances.filterNot { it.isPost }.map { it.toTokenBalance() },
                postTokenBalances = balances.filter { it.isPost }.map { it.toTokenBalance() },
                logMessages = SolanaLogMessagesJson.decode(tx.logMessages),
                rewards = tx.rewards,
            )
        }
    }

    private fun SolanaAccountEntity.toAccount() = SolanaTransaction.Account(
        index = position,
        pubkey = pubkey,
        isSigner = isSigner,
        isWritable = isWritable,
        source = source,
        preBalance = preBalance?.toSol(),
        postBalance = postBalance?.toSol(),
    )

    private fun List<SolanaInstructionEntity>.toInstructions(): List<SolanaTransaction.Instruction> {
        val callsByInstruction = filter { it.innerIndex != SolanaInstructionEntity.TOP_LEVEL }
            .groupBy { it.instructionIndex }

        return filter { it.innerIndex == SolanaInstructionEntity.TOP_LEVEL }
            .sortedBy { it.instructionIndex }
            .map { instruction ->
                val calls = callsByInstruction[instruction.instructionIndex].orEmpty()
                    .sortedBy { it.innerIndex }
                    .map { it.toInstruction(innerInstructions = emptyList()) }

                instruction.toInstruction(innerInstructions = calls)
            }
    }

    private fun SolanaInstructionEntity.toInstruction(innerInstructions: List<SolanaTransaction.Instruction>) =
        SolanaTransaction.Instruction(
            programId = programId,
            program = program,
            parsed = parsed,
            accounts = accounts?.split(ACCOUNT_SEPARATOR)?.filter(String::isNotEmpty).orEmpty(),
            data = data,
            stackHeight = stackHeight,
            innerInstructions = innerInstructions,
        )

    private fun SolanaTokenBalanceEntity.toTokenBalance() = SolanaTransaction.TokenBalance(
        accountIndex = accountIndex,
        mint = mint,
        owner = owner,
        programId = programId,
        amount = amount?.toBigIntegerOrNull(),
        decimals = decimals,
        uiAmount = uiAmountString?.toBigDecimalOrNull(),
    )

    private fun Long.toSol(): BigDecimal = BigDecimal.valueOf(this).movePointLeft(coinDecimals)
}