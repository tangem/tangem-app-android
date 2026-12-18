package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.csv.blockpit.BlockpitRemarkTexts as Texts
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import java.util.Locale

/**
 * The first two lines of the Comment: what the transaction did, in the words of its [TxType], and how its fee was paid.
 * A type that is a guess says so in its own line.
 */
internal object BlockpitTypeLines {

    fun type(type: TxType): String = when (type) {
        is TxType.Transfer -> transfer(type)
        is TxType.Approve -> approve(type)
        is TxType.Swap -> swap(type)
        TxType.FeePayment -> Texts.TYPE_FEE_PAYMENT
        is TxType.IncentiveClaim -> Texts.TYPE_INCENTIVE_CLAIM
        is TxType.AccountActivation -> Texts.TYPE_ACCOUNT_ACTIVATION
        is TxType.ContractCall -> format(
            Texts.TYPE_CONTRACT_CALL,
            type.methodId ?: Texts.NO_VALUE,
            type.methodName ?: Texts.NO_VALUE,
        )
        is TxType.Staking -> staking(type)
        is TxType.Yield -> yield(type)
        is TxType.Joint.Transfer -> format(
            Texts.TYPE_JOINT_TRANSFER,
            amountOf(type.amount),
            BlockpitCsv.shortenAddress(type.recipient),
            type.signaturesCount,
            type.refundCap?.let(::amountOf) ?: Texts.SIDE_UNKNOWN,
        )
    }

    fun fee(feeType: TxFeeType): String = when (feeType) {
        is TxFeeType.Network -> format(Texts.FEE_NETWORK, amountOf(feeType.fee))
        is TxFeeType.Gasless -> format(Texts.FEE_GASLESS, amountOf(feeType.fee))
        TxFeeType.None -> Texts.FEE_NONE
    }

    private fun transfer(type: TxType.Transfer): String =
        if (type.yieldWithdrawal != null) Texts.TYPE_TRANSFER_WITH_WITHDRAWAL else Texts.TYPE_TRANSFER

    /**
     * Whether the type came with a withdrawal from the yield module, said for every type that can carry one, so that a
     * reader sees the absence too. `null` for a type that cannot. A withdrawal is told by what it paid out, where it
     * came from, and whether it is written as a row of its own.
     */
    fun yieldWithdrawal(type: TxType, isRow: Boolean): String? {
        val carrier = type as? TxType.WithYieldWithdrawal ?: return null
        val withdrawal = carrier.yieldWithdrawal ?: return Texts.YIELD_WITHDRAWAL_NONE

        return format(
            Texts.YIELD_WITHDRAWAL_PRESENT,
            withdrawal.amount?.let(::amountOf) ?: Texts.NO_VALUE,
            assetOf(withdrawal.tokenContract),
            withdrawal.moduleAddress?.let(BlockpitCsv::shortenAddress) ?: Texts.NO_VALUE,
            if (isRow) Texts.YIELD_WITHDRAWAL_AS_ROW else Texts.YIELD_WITHDRAWAL_NO_ROW,
        )
    }

    /** The type line of the row that holds a withdrawal from yield: it names the type the withdrawal came with */
    fun yieldWithdrawalRow(type: TxType): String = format(Texts.TYPE_YIELD_WITHDRAWAL_ROW, carrierName(type))

    private fun carrierName(type: TxType): String = when (type) {
        is TxType.Transfer -> "Transfer"
        is TxType.Swap -> "Swap"
        is TxType.ContractCall -> "ContractCall"
        else -> Texts.NO_VALUE
    }

    private fun approve(type: TxType.Approve): String {
        val allowance = type.allowance
        val limit = when {
            allowance == null -> Texts.ALLOWANCE_UNKNOWN_TOKEN
            allowance.value == null -> Texts.ALLOWANCE_UNLIMITED
            allowance.value?.signum() == 0 -> Texts.ALLOWANCE_REVOKE
            else -> amountOf(allowance)
        }

        return format(
            Texts.TYPE_APPROVE,
            BlockpitCsv.shortenAddress(type.spender),
            BlockpitCsv.shortenAddress(type.tokenContract),
            limit,
        )
    }

    private fun swap(type: TxType.Swap): String {
        val from = type.from?.let(::amountOf) ?: Texts.SIDE_UNKNOWN
        val to = type.to?.let(::amountOf) ?: Texts.SIDE_UNKNOWN
        val heuristic = type.heuristic ?: return format(Texts.TYPE_SWAP, from, to)

        return format(
            Texts.TYPE_SWAP_HEURISTIC,
            heuristic.methodId ?: Texts.NO_VALUE,
            heuristic.methodName,
            from,
            to,
        )
    }

    private fun staking(type: TxType.Staking): String = when (type) {
        is TxType.Staking.Stake -> type.reward?.let { format(Texts.TYPE_STAKE_WITH_REWARD, amountOf(it)) }
            ?: Texts.TYPE_STAKE
        is TxType.Staking.Unstake -> Texts.TYPE_UNSTAKE
        is TxType.Staking.Withdraw -> Texts.TYPE_STAKING_WITHDRAW
        is TxType.Staking.ClaimRewards -> Texts.TYPE_CLAIM_REWARDS
        is TxType.Staking.Restake -> Texts.TYPE_RESTAKE
        is TxType.Staking.Vote -> format(
            Texts.TYPE_VOTE,
            BlockpitCsv.shortenAddress(type.votes.firstOrNull()?.validatorAddress.orEmpty()),
        )
    }

    private fun yield(type: TxType.Yield): String = when (type) {
        is TxType.Yield.Deposit -> format(Texts.TYPE_YIELD_DEPOSIT, assetOf(type.tokenContract))
        is TxType.Yield.TopUp -> Texts.TYPE_YIELD_TOP_UP
        is TxType.Yield.Exit -> format(Texts.TYPE_YIELD_EXIT, assetOf(type.tokenContract))
        is TxType.Yield.Withdraw -> format(Texts.TYPE_YIELD_WITHDRAW, assetOf(type.tokenContract), withdrawal(type))
        is TxType.Yield.DeployModule -> format(Texts.TYPE_YIELD_DEPLOY, BlockpitCsv.shortenAddress(type.moduleAddress))
        is TxType.Yield.InitToken -> format(Texts.TYPE_YIELD_INIT_TOKEN, BlockpitCsv.shortenAddress(type.tokenContract))
        is TxType.Yield.ReactivateToken ->
            format(Texts.TYPE_YIELD_REACTIVATE, BlockpitCsv.shortenAddress(type.tokenContract))
    }

    private fun withdrawal(type: TxType.Yield.Withdraw): String =
        type.requestedAmount?.let { format(Texts.WITHDRAW_PARTIAL_OF, BlockpitCsv.formatAmount(it)) }
            ?: Texts.WITHDRAW_PARTIAL

    private fun assetOf(tokenContract: String?): String =
        tokenContract?.let(BlockpitCsv::shortenAddress) ?: Texts.COIN_OF_NETWORK

    private fun amountOf(amount: TxAmount): String {
        val value = amount.value?.let(BlockpitCsv::formatAmount) ?: Texts.NO_VALUE

        return format(Texts.AMOUNT_OF_ASSET, value, amount.currency.symbol)
    }

    private fun format(template: String, vararg args: Any): String = String.format(Locale.ROOT, template, *args)
}