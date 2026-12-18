package com.tangem.data.txhistory.solana.converter

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.tangem.domain.txhistory.models.SolanaTransaction
import java.math.BigDecimal

/**
 * What a Solana transaction did to one wallet, read from the transaction as the node sent it: who signed it and paid
 * for it, how the balances of the wallet changed, and which programs the instructions called.
 *
 * Solana has no sender and recipient. What the wallet got or gave is the change of its balances: its own SOL balance
 * and the balances of the token accounts it owns. The fee is the fee payer's, so it is taken out of the SOL change when the
 * wallet paid it.
 *
 * @property isSigner the wallet signed the transaction
 * @property isFeePayer the wallet is the first account of the transaction, the one that pays the fee
 * @property isFailed the transaction failed on chain: nothing but the fee moved
 * @property fee what the transaction paid, whoever paid it
 * @property solChange how the SOL balance of the wallet changed, without the fee the wallet paid
 * @property solChangeWithoutRent the same without the rent of the token accounts that the wallet opened or closed in
 * this transaction: that deposit pays for an account, it is no part of what a swap exchanged or a transfer sent
 * @property solCounterparty who the SOL went to or came from, `null` when it is not one address
 * @property tokenChanges how the token balances of the wallet changed, one entry for each token that did
 * @property steps the instructions in the order they ran, each followed by the calls it made
 */
@Suppress("LongParameterList")
internal class SolanaWalletFlow private constructor(
    val isSigner: Boolean,
    val isFeePayer: Boolean,
    val isFailed: Boolean,
    val fee: BigDecimal,
    val solChange: BigDecimal,
    val solChangeWithoutRent: BigDecimal,
    val solCounterparty: String?,
    val tokenChanges: List<TokenChange>,
    val steps: List<Step>,
) {

    /**
     * @property amount how much of the token the wallet gained, negative when it lost
     * @property counterparty who the token went to or came from, `null` when it is not one address
     */
    data class TokenChange(
        val mint: String,
        val decimals: Int,
        val amount: BigDecimal,
        val counterparty: String?,
    ) {

        /** The node does not tell an NFT from a token: one piece of a token that has no decimals is taken for one */
        val isNft: Boolean get() = decimals == 0 && amount.abs().compareTo(BigDecimal.ONE) == 0
    }

    /**
     * One instruction of the transaction.
     *
     * @property type the kind of the instruction when the node read it, `null` for a program it does not know
     * @property info what the node read out of the instruction, empty when it did not
     * @property isTopLevel the transaction itself asked for it, no program called it
     */
    data class Step(
        val programId: String?,
        val program: String?,
        val type: String?,
        val info: Map<String, Any?>,
        val isTopLevel: Boolean,
    ) {

        val isStake: Boolean get() = programId == SolanaPrograms.STAKE || program == STAKE_PROGRAM_NAME

        val isTransfer: Boolean
            get() = (programId == SolanaPrograms.SYSTEM || programId in TOKEN_PROGRAMS) && type in TRANSFER_TYPES
    }

    /** The wallet's own account took part: it signed the transaction or its SOL balance changed */
    val isParty: Boolean = isSigner || solChange.signum() != 0

    /** Something moved for the wallet, the rent of its token accounts not counted */
    val hasMovement: Boolean = solChangeWithoutRent.signum() != 0 || tokenChanges.isNotEmpty()

    val programIds: List<String> = steps.mapNotNull(Step::programId).distinct()

    /** The programs the transaction itself called, not the ones they called in turn */
    val topLevelProgramIds: List<String> = steps.filter(Step::isTopLevel).mapNotNull(Step::programId).distinct()

    /** The kinds of the stake instructions the wallet sent itself: `delegate`, `deactivate`, `withdraw`... */
    val stakeTypes: Set<String> = steps.filter { it.isTopLevel && it.isStake }.mapNotNullTo(linkedSetOf(), Step::type)

    val hasStakeInstruction: Boolean = steps.any { it.isTopLevel && it.isStake }

    val hasTransfer: Boolean = steps.any(Step::isTransfer)

    /** The DEX or the aggregator the transaction called anywhere, `null` when it called none */
    val exchange: String? = programIds.firstNotNullOfOrNull(SolanaPrograms.exchanges::get)

    /** The programs the transaction called itself that are neither a DEX nor an account-keeping one */
    val otherTopLevelProgramIds: List<String> = topLevelProgramIds.filter {
        it !in SolanaPrograms.infrastructure && it != SolanaPrograms.STAKE
    }

    /** The name of the first thing the transaction asked for, apart from setting its compute budget */
    val callName: String? = steps
        .firstOrNull { it.isTopLevel && it.programId != SolanaPrograms.COMPUTE_BUDGET }
        ?.let { step ->
            val program = step.program ?: step.programId?.let { SolanaPrograms.nameOf(it) ?: it }

            if (step.type != null) "$program:${step.type}" else program
        }

    /**
     * The changes of the tokens that are assets. An NFT is none: the report does not list it, whatever moved along with
     * it stays. A token the app knows is no NFT even when one piece of it moved.
     *
     * @param symbolOf what the app calls the token of a mint, `null` when it does not know the token
     */
    fun assetChanges(symbolOf: (mint: String) -> String?): List<TokenChange> =
        tokenChanges.filterNot { it.isNft && symbolOf(it.mint) == null }

    companion object {

        private const val STAKE_PROGRAM_NAME = "stake"
        private const val TYPE_FIELD = "type"
        private const val INFO_FIELD = "info"
        private val TOKEN_PROGRAMS = setOf(SolanaPrograms.SPL_TOKEN, SolanaPrograms.TOKEN_2022)
        private val TRANSFER_TYPES = setOf("transfer", "transferChecked", "transferWithSeed")
        private val SYSTEM_TRANSFER_TYPES = setOf("transfer", "transferWithSeed")
        private val CREATE_TYPES = setOf("createAccount", "createAccountWithSeed")
        private const val CLOSE_TYPE = "closeAccount"
        private const val SOURCE = "source"
        private const val DESTINATION = "destination"
        private const val NEW_ACCOUNT = "newAccount"
        private const val ACCOUNT = "account"

        private val infoAdapter = Moshi.Builder().build().adapter<Map<String, Any?>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
        )

        fun of(tx: SolanaTransaction, address: String): SolanaWalletFlow {
            val steps = tx.steps()
            val wallet = tx.accounts.firstOrNull { it.pubkey == address }
            val isFeePayer = tx.accounts.firstOrNull()?.pubkey == address
            val isFailed = tx.error != null
            val solChange = wallet?.let { it.postBalance.orZero() - it.preBalance.orZero() }.orZero()
            val solChangeWithoutFee = if (isFeePayer) solChange + tx.fee else solChange
            val rent = if (isFailed) BigDecimal.ZERO else tx.rentOfTokenAccounts(address, steps)
            val tokenAccounts = tx.tokenAccountsOf()

            return SolanaWalletFlow(
                isSigner = wallet?.isSigner == true,
                isFeePayer = isFeePayer,
                isFailed = isFailed,
                fee = tx.fee,
                solChange = solChangeWithoutFee,
                solChangeWithoutRent = solChangeWithoutFee + rent,
                solCounterparty = solCounterparty(steps, address, solChangeWithoutFee + rent),
                tokenChanges = tx.tokenChanges(address).map { change ->
                    change.copy(
                        counterparty = tokenCounterparty(
                            steps = steps,
                            tokenAccounts = tokenAccounts,
                            address = address,
                            change = change,
                        ),
                    )
                },
                steps = steps,
            )
        }

        private fun SolanaTransaction.steps(): List<Step> = instructions.flatMap { instruction ->
            listOf(instruction.toStep(isTopLevel = true)) +
                instruction.innerInstructions.map { it.toStep(isTopLevel = false) }
        }

        private fun SolanaTransaction.Instruction.toStep(isTopLevel: Boolean): Step {
            val parsedInfo = parsed?.let { runCatching { infoAdapter.fromJson(it) }.getOrNull() }.orEmpty()

            return Step(
                programId = programId,
                program = program,
                type = parsedInfo[TYPE_FIELD] as? String,
                info = (parsedInfo[INFO_FIELD] as? Map<*, *>).orEmpty().mapKeys { it.key.toString() },
                isTopLevel = isTopLevel,
            )
        }

        private fun SolanaTransaction.tokenChanges(address: String): List<TokenChange> {
            val owned = postTokenBalances.map { it to 1 } + preTokenBalances.map { it to -1 }

            return owned
                .filter { (balance, _) -> balance.owner == address }
                .groupBy { (balance, _) -> balance.mint }
                .mapNotNull { (mint, entries) ->
                    val amount = entries.fold(BigDecimal.ZERO) { sum, (balance, sign) ->
                        sum + balance.units().multiply(BigDecimal(sign))
                    }
                    val decimals = entries.firstNotNullOfOrNull { (balance, _) -> balance.decimals } ?: 0

                    TokenChange(mint = mint, decimals = decimals, amount = amount, counterparty = null)
                        .takeIf { amount.signum() != 0 }
                }
        }

        private fun SolanaTransaction.TokenBalance.units(): BigDecimal =
            uiAmount ?: amount?.toBigDecimal()?.movePointLeft(decimals ?: 0) ?: BigDecimal.ZERO

        /**
         * What the wallet paid to open token accounts and got back for the ones it closed in this transaction: the
         * lamports of those accounts that are not the wrapped SOL they hold, which is the rent of the account. An

         * (its own, or the recipient's), and the refund of a closed one went to the wallet. A token account that
         * someone else opened for the wallet cost the wallet nothing.
         */
        private fun SolanaTransaction.rentOfTokenAccounts(address: String, steps: List<Step>): BigDecimal {
            val createdByWallet = steps
                .filter { it.programId == SolanaPrograms.SYSTEM && it.type in CREATE_TYPES }
                .filter { it.info[SOURCE] == address }
                .mapNotNull { it.info[NEW_ACCOUNT] as? String }
                .toSet()
            val closedToWallet = steps
                .filter { it.programId in TOKEN_PROGRAMS && it.type == CLOSE_TYPE && it.info[DESTINATION] == address }
                .mapNotNull { it.info[ACCOUNT] as? String }
                .toSet()
            val opened = postTokenBalances.sumOf { balance ->
                accountOf(balance)?.takeIf { it.pubkey in createdByWallet }
                    ?.let { it.postBalance.orZero() - balance.wrappedSol() }
                    .orZero()
            }
            val closed = preTokenBalances.sumOf { balance ->
                accountOf(balance)?.takeIf { it.pubkey in closedToWallet }
                    ?.let { it.preBalance.orZero() - balance.wrappedSol() }
                    .orZero()
            }

            return opened - closed
        }

        private fun SolanaTransaction.accountOf(balance: SolanaTransaction.TokenBalance) =
            accounts.firstOrNull { it.index == balance.accountIndex }

        private fun SolanaTransaction.TokenBalance.wrappedSol(): BigDecimal =
            if (mint == SolanaPrograms.WRAPPED_SOL_MINT) units() else BigDecimal.ZERO

        private class TokenAccount(val owner: String?, val mint: String)

        private fun SolanaTransaction.tokenAccountsOf(): Map<String, TokenAccount> {
            val pubkeys = accounts.associate { it.index to it.pubkey }

            return (preTokenBalances + postTokenBalances).mapNotNull { balance ->
                pubkeys[balance.accountIndex]?.let { it to TokenAccount(balance.owner, balance.mint) }
            }.toMap()
        }

        private fun solCounterparty(steps: List<Step>, address: String, change: BigDecimal): String? {
            if (change.signum() == 0) return null
            val isOutgoing = change.signum() < 0

            return steps.filter { it.programId == SolanaPrograms.SYSTEM && it.type in SYSTEM_TRANSFER_TYPES }
                .mapNotNull { step ->
                    val source = step.info["source"] as? String
                    val destination = step.info["destination"] as? String

                    when {
                        isOutgoing && source == address -> destination
                        !isOutgoing && destination == address -> source
                        else -> null
                    }
                }
                .distinct()
                .singleOrNull()
        }

        private fun tokenCounterparty(
            steps: List<Step>,
            tokenAccounts: Map<String, TokenAccount>,
            address: String,
            change: TokenChange,
        ): String? {
            val isOutgoing = change.amount.signum() < 0

            return steps.filter { it.programId in TOKEN_PROGRAMS && it.type in TRANSFER_TYPES }
                .mapNotNull { step ->
                    val source = step.info["source"] as? String
                    val destination = step.info["destination"] as? String
                    val sourceAccount = tokenAccounts[source]
                    val destinationAccount = tokenAccounts[destination]
                    val mint = sourceAccount?.mint ?: destinationAccount?.mint

                    when {
                        mint != change.mint -> null
                        isOutgoing && sourceAccount?.owner == address -> destinationAccount?.owner ?: destination
                        !isOutgoing && destinationAccount?.owner == address -> sourceAccount?.owner ?: source
                        else -> null
                    }
                }
                .distinct()
                .singleOrNull()
        }

        private fun BigDecimal?.orZero(): BigDecimal = this ?: BigDecimal.ZERO
    }
}