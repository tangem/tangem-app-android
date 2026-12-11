package com.tangem.data.txhistory.type

import com.tangem.data.txhistory.solana.converter.SolanaPrograms
import com.tangem.data.txhistory.solana.converter.SolanaWalletFlow
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import java.math.BigDecimal

/**
 * The rules for the transactions of Solana, which the node gives whole, with the balances of every account before and
 * after. Nothing in them says who sent what: what the wallet did is read from how its balances changed and which
 * programs the instructions called, see [SolanaWalletFlow].
 *
 * - Staking: a stake instruction the wallet sent itself names the type, `deactivate` before `delegate` before
 *   `withdraw`, as the history always did. A stake instruction that a swap's route called in turn is no staking.
 * - A transaction the wallet did not sign is something it received: a transfer, whatever the sender's programs were.
 * - A call to a DEX or an aggregator that is known by its address is a swap. A call to any other program is taken for a
 *   swap only when it left the wallet one asset less and another one more, and is marked as a guess.
 * - What is left is a transfer when it moved something with a plain transfer instruction, and a contract call
 *   otherwise, named after the first thing it asked for.
 * - The fee is the network's when the wallet paid it, and nothing otherwise. Solana has no gasless fee collectors
 *   among the addresses the app knows.
 *
 * @property currencies names the assets: the node names a token by its mint only, so what the app has cached for the
 * network says what it is called
 */
internal class SolanaRules(
    private val context: TxTypeContext,
    private val currencies: CurrencyResolver,
) {

    private val coin = context.coin

    /** One asset the wallet gained or lost: `null` mint is SOL */
    private class Change(val mint: String?, val decimals: Int, val amount: BigDecimal, val counterparty: String?) {

        val isNft: Boolean get() = mint != null && decimals == 0 && amount.abs().compareTo(BigDecimal.ONE) == 0
    }

    fun detect(transaction: SolanaTransaction): TxTypeResult {
        val flow = SolanaWalletFlow.of(transaction, context.address)

        return TxTypeResult(
            type = typeOf(transaction, flow),
            feeType = feeTypeOf(flow),
            status = if (flow.isFailed) TxStatus.Failed else TxStatus.Confirmed,
        )
    }

    private fun typeOf(transaction: SolanaTransaction, flow: SolanaWalletFlow): TxType = when {
        flow.isSigner && flow.hasStakeInstruction -> stakingOf(transaction, flow)
        !flow.isSigner -> transferOf(flow) ?: contractCallOf(flow)
        flow.exchange != null -> swapOf(flow, heuristic = null)
        flow.otherTopLevelProgramIds.isNotEmpty() -> swapByChanges(flow) ?: contractCallOf(flow)
        flow.hasTransfer -> transferOf(flow) ?: contractCallOf(flow)
        else -> contractCallOf(flow)
    }

    /**
     * A stake is the balance of its stake account, which is what the account delegates and what leaves when it
     * deactivates; the vote account of the delegation is the validator. What a withdrawal takes is named by the
     * instruction. Only the delegation names the validator, the other two do not.
     */
    private fun stakingOf(transaction: SolanaTransaction, flow: SolanaWalletFlow): TxType {
        fun stakeStep(type: String) = flow.steps.firstOrNull { it.isTopLevel && it.isStake && it.type == type }

        return when {
            STAKE_DEACTIVATE in flow.stakeTypes -> TxType.Staking.Unstake(
                amount = stakeAccountBalance(transaction, stakeStep(STAKE_DEACTIVATE)),
                validatorAddress = null,
            )
            STAKE_DELEGATE in flow.stakeTypes -> stakeStep(STAKE_DELEGATE).let { step ->
                TxType.Staking.Stake(
                    amount = stakeAccountBalance(transaction, step),
                    validatorAddress = step?.info?.get(VOTE_ACCOUNT) as? String,
                )
            }
            STAKE_WITHDRAW in flow.stakeTypes -> TxType.Staking.Withdraw(
                amount = withdrawnAmount(stakeStep(STAKE_WITHDRAW)),
                validatorAddress = null,
            )
            else -> contractCallOf(flow)
        }
    }

    private fun stakeAccountBalance(transaction: SolanaTransaction, step: SolanaWalletFlow.Step?): TxAmount? {
        val stakeAccount = step?.info?.get(STAKE_ACCOUNT) as? String ?: return null
        val balance = transaction.accounts.firstOrNull { it.pubkey == stakeAccount }?.postBalance ?: return null

        return TxAmount(currency = coin, value = balance)
    }

    private fun withdrawnAmount(step: SolanaWalletFlow.Step?): TxAmount? {
        val lamports = step?.info?.get(LAMPORTS)?.toString()
            ?.toBigDecimalOrNull()?.toBigInteger() ?: return null

        return TxAmount(currency = coin, value = BigDecimal(lamports, coin.decimals))
    }

    /**
     * What moved for the wallet: the SOL it sent or got, without the rent of the token accounts, or the one token whose
     * balance changed. `null` when nothing moved (a transaction that failed) or when several assets did.
     */
    private fun transferOf(flow: SolanaWalletFlow): TxType.Transfer? {
        val change = changesOf(flow).singleOrNull() ?: return null

        return netTransfer(
            currency = change.toAmount().currency,
            movements = listOf(Movement(change.amount.abs(), change.amount.signum() < 0, change.counterparty)),
        )
    }

    private fun contractCallOf(flow: SolanaWalletFlow) = TxType.ContractCall(
        methodId = null,
        methodName = flow.callName,
        transfer = transferOf(flow),
    )

    /**
     * The two sides are what the wallet gave and received, each one asset and without the rent of the token accounts
     * the transaction opened or closed; a side with several assets is not guessed at.
     */
    private fun swapOf(flow: SolanaWalletFlow, heuristic: TxType.Swap.Heuristic?): TxType.Swap {
        val changes = changesOf(flow)

        return TxType.Swap(
            from = changes.filter { it.amount.signum() < 0 }.singleOrNull()?.toAmount(),
            to = changes.filter { it.amount.signum() > 0 }.singleOrNull()?.toAmount(),
            heuristic = heuristic,
        )
    }

    /**
     * A call to a program nobody told us about is taken for a swap only when the wallet gave exactly one asset and
     * received exactly one other, neither of them an NFT: a mint or a claim moves the same assets. A failed call moves
     * nothing, so it is never taken for one.
     */
    private fun swapByChanges(flow: SolanaWalletFlow): TxType.Swap? {
        val changes = changesOf(flow)
        val isSwapShape = !flow.isFailed &&
            changes.count { it.amount.signum() < 0 } == 1 &&
            changes.count { it.amount.signum() > 0 } == 1 &&
            changes.none(Change::isNft)
        if (!isSwapShape) return null

        val programId = flow.otherTopLevelProgramIds.first()
        val heuristic = TxType.Swap.Heuristic(
            methodId = null,
            methodName = SolanaPrograms.nameOf(programId) ?: programId,
        )

        return swapOf(flow, heuristic)
    }

    private fun changesOf(flow: SolanaWalletFlow): List<Change> = buildList {
        if (flow.solChangeWithoutRent.signum() != 0) {
            add(
                Change(
                    mint = null,
                    decimals = coin.decimals,
                    amount = flow.solChangeWithoutRent,
                    counterparty = flow.solCounterparty,
                ),
            )
        }
        flow.tokenChanges.forEach {
            add(Change(mint = it.mint, decimals = it.decimals, amount = it.amount, counterparty = it.counterparty))
        }
    }

    private fun Change.toAmount(): TxAmount {
        val value = amount.abs()
        if (mint == null) return TxAmount(currency = coin, value = value)

        return TxAmount(currency = currencies.tokenByAddress(mint, decimals), value = value)
    }

    private fun feeTypeOf(flow: SolanaWalletFlow): TxFeeType =
        if (flow.isFeePayer) TxFeeType.Network(fee = TxAmount(currency = coin, value = flow.fee)) else TxFeeType.None

    private companion object {
        const val STAKE_ACCOUNT = "stakeAccount"
        const val VOTE_ACCOUNT = "voteAccount"
        const val LAMPORTS = "lamports"
        const val STAKE_DEACTIVATE = "deactivate"
        const val STAKE_DELEGATE = "delegate"
        const val STAKE_WITHDRAW = "withdraw"
    }
}