package com.tangem.data.txhistory.csv.blockpit

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import java.math.BigDecimal

/** Which list of the explorer a leg comes from */
internal enum class BlockpitLegSource(val title: String) {
    Call("call"),
    Internal("internal"),
    Token("token"),
    Utxo("utxo"),
    Reward("reward"),
    Balance("balance"),
    Type("type"),
}

/**
 * One movement of an asset with an amount, as one record of the explorer says it.
 *
 * @property counterparty where the asset went when [isOutgoing], where it came from otherwise
 */
internal data class BlockpitLeg(
    val asset: String,
    val amount: BigDecimal,
    val isCoin: Boolean,
    val isOutgoing: Boolean,
    val counterparty: String?,
    val source: BlockpitLegSource,
)

/** What an asset column of a row holds: the asset and how much of it */
internal data class BlockpitAmount(val asset: String, val amount: BigDecimal)

/**
 * What can be said about one transaction before deciding how to write it. A leg is a movement of an asset with an
 * amount: a failed transaction moves nothing, and a zero movement is no leg.
 *
 * The fee comes from [feeType], not from the legs. The leg that paid a gasless fee is the one leg that is not a
 * movement of the transaction itself, so it is left out of [outgoing] and kept apart in [feeLeg].
 *
 * The asset columns come from the type when it names what moved: the net of a transfer, the two sides of a swap, what
 * a stake, a deposit or a claim gave or got, however many legs the records show. A type that names nothing (an
 * approval, a call of a contract nobody knows) leaves it to the legs, which fill the columns when there is at most one
 * each way.
 * A transaction that failed, a transfer to oneself, a leg that cannot be read and an outgoing leg nobody did for the
 * address leave the columns empty.
 *
 * The [label] follows what the columns hold: both sides are a `Trade`, one side is a `Withdrawal` or a `Deposit`. When
 * no asset is in the columns and the address paid a fee, the fee is what the row is about: it is the outgoing asset,
 * the label is `Fee`, and the fee columns stay empty so that it is not counted twice. A row that has no label is not
 * written.
 *
 * A withdrawal from the yield module that came with the type ([TxType.WithYieldWithdrawal]) is not in the columns of
 * the row, whose asset is what the address did with the funds. It moved the funds from the module to the address, and
 * the supply of the module was written as a `Withdrawal`, so [yieldWithdrawalAmount] is the incoming asset of a row of
 * its own.
 */
internal class BlockpitFacts(
    info: BlockpitInfo,
    val type: TxType,
    val feeType: TxFeeType,
) {

    val hasCall: Boolean = info.hasCall
    val isSignedByUs: Boolean = info.isSignedByUs
    val isFailed: Boolean = info.isFailed
    val isContractCreation: Boolean = info.isContractCreation
    val isSelfTransfer: Boolean = info.isSelfTransfer
    val suspiciousToken: BlockpitInfo.SuspiciousToken? = info.suspiciousToken

    /** What the account paid for the transaction, `null` for a free one */
    val fee: TxAmount? = when (feeType) {
        is TxFeeType.Network -> feeType.fee.takeIf { it.value.isPositive() }
        is TxFeeType.Gasless -> feeType.fee
        TxFeeType.None -> null
    }

    val methodId: String? = info.methodId
    val methodName: String? = info.methodName

    /** Every leg the records show, in their order, the one that paid the gasless fee included */
    val recordLegs: List<BlockpitLeg>
    val feeLeg: BlockpitLeg?
    val outgoing: List<BlockpitLeg>
    val incoming: List<BlockpitLeg>
    val hasUnreadableAmount: Boolean

    init {
        // A failed transaction moved nothing, though BlockBook still lists the transfers of its reverted calls
        val movements = if (info.isFailed) emptyList() else info.movements
        val feeMovement = movements.firstOrNull { it.paidGaslessFee() }
        val receiptKey = (type as? TxType.Staking.Unstake)?.validatorAddress?.lowercase()
        val legs = movements.map { movement -> movement to movement.toLeg() }
        val transferLegs = legs
            .filter { (movement, _) -> movement !== feeMovement && !movement.isBurntReceipt(receiptKey) }
            .mapNotNull { it.second }

        hasUnreadableAmount = movements.any { it.amount == null && !it.isBurntReceipt(receiptKey) }
        recordLegs = legs.mapNotNull { it.second }
        feeLeg = legs.firstOrNull { (movement, _) -> movement === feeMovement }?.second
        outgoing = transferLegs.filter(BlockpitLeg::isOutgoing)
        incoming = transferLegs.filterNot(BlockpitLeg::isOutgoing)
    }

    /**
     * The account's own transaction, or one a gasless service sent for it and was paid for: what leaves is its own. The
     * top-up of the account's own yield module is another: the relayer makes it, and what leaves goes to the module.
     */
    val isAuthorizedByUs: Boolean = isSignedByUs || feeType is TxFeeType.Gasless || isTopUpOfOwnModule()

    /**
     * An asset leaving the address in a transaction nobody did for it was never sent by it: a token event can be made up
     * by whoever wrote the contract. A leg read from the balances of the address is no event, the chain's own accounting
     * has it, so what left the address in someone else's transaction (its offer filled by a taker, its check cashed)
     * did leave it.
     */
    val hasForeignOutgoing: Boolean =
        !isAuthorizedByUs && outgoing.any { it.source != BlockpitLegSource.Balance }

    /** What the type names as moved, `null` when it names nothing or the transaction is not one to read it from */
    private val typeSides: TypeSides? = typeSidesOf(type)?.takeIf {
        !isFailed && !isSelfTransfer && !hasUnreadableAmount && !hasForeignOutgoing && it.isReadable()
    }

    /** The columns are filled from what the type names, not from the legs */
    val isFilledFromType: Boolean = typeSides != null

    /** The columns are filled from the sides of a swap, not from the legs */
    val isFilledFromSwap: Boolean = isFilledFromType && type is TxType.Swap

    /** At most one leg each way, and not the same asset both ways: they fit the columns of one row as they are */
    private val canLegsFitColumns: Boolean = !hasUnreadableAmount &&
        !hasForeignOutgoing &&
        outgoing.size <= 1 &&
        incoming.size <= 1 &&
        (outgoing.isEmpty() || incoming.isEmpty() || outgoing.single().asset != incoming.single().asset)

    /** What the asset columns can be filled with: what the type names or the legs that fit them */
    val isObvious: Boolean = isFilledFromType || canLegsFitColumns

    private val ownOutgoing: BlockpitLeg? = typeSides?.outgoingLeg()
        ?: outgoing.firstOrNull().takeIf { typeSides == null && canLegsFitColumns }
    private val ownIncoming: BlockpitLeg? = typeSides?.incomingLeg()
        ?: incoming.firstOrNull().takeIf { typeSides == null && canLegsFitColumns }

    private val paidFee: BlockpitAmount? = fee?.let { paid ->
        paid.value?.let { BlockpitAmount(asset = paid.currency.symbol, amount = it) }
    }

    /**
     * The fee is all the row says: a payment of a fee alone, or a transaction that moved no asset into the columns (a
     * failed one, an approval, a call that did nothing for the address) but cost the address a fee.
     */
    val isFeeRow: Boolean = paidFee != null &&
        (type == TxType.FeePayment || ownOutgoing == null && ownIncoming == null)

    val outgoingColumn: BlockpitAmount? = if (isFeeRow) paidFee else ownOutgoing?.toAmount()
    val incomingColumn: BlockpitAmount? = ownIncoming?.toAmount().takeUnless { isFeeRow }

    /** The fee columns: the row of a fee has the fee in the outgoing column, so they are empty for it */
    val feeAsset: String? = fee?.currency?.symbol.takeUnless { isFeeRow }
    val feeAmount: BigDecimal? = fee?.value.takeUnless { isFeeRow }

    /** What the columns hold decides the label; `null` when they hold nothing, and then the row is not written */
    val label: BlockpitLabel? = when {
        isFeeRow -> BlockpitLabel.Fee
        outgoingColumn != null && incomingColumn != null -> BlockpitLabel.Trade
        outgoingColumn != null -> BlockpitLabel.Withdrawal
        incomingColumn != null && type is TxType.Staking.ClaimRewards -> BlockpitLabel.Staking
        incomingColumn != null && type is TxType.IncentiveClaim -> BlockpitLabel.Interest
        incomingColumn != null -> BlockpitLabel.Deposit
        else -> null
    }

    /** What the yield module paid out to the address before the type did its part, a row of its own when it is known */
    val yieldWithdrawalAmount: BlockpitAmount? = (type as? TxType.WithYieldWithdrawal)
        ?.yieldWithdrawal
        ?.amount
        ?.takeIf { !isFailed && !hasUnreadableAmount && !hasForeignOutgoing }
        ?.let { paid -> paid.value?.takeIf { it.signum() > 0 }?.let { BlockpitAmount(paid.currency.symbol, it) } }

    /** The legs could be told apart and do not fit the columns: this is what stays for a reader to sort out */
    val isUnsorted: Boolean = !isObvious && !hasUnreadableAmount && !hasForeignOutgoing

    val hasNoLegs: Boolean = outgoing.isEmpty() && incoming.isEmpty()

    /** The one asset a transaction only sends, `null` for any other shape */
    val onlyOutgoing: BlockpitLeg? = ownOutgoing.takeIf { ownIncoming == null }

    /** The one asset a transaction only receives, `null` for any other shape */
    val onlyIncoming: BlockpitLeg? = ownIncoming.takeIf { ownOutgoing == null }

    /** Who sent what came in, as far as the records say */
    val sender: String? = info.sender

    /** The leg of the gasless fee is told by its asset and amount: the leg of an account does not name who it paid */
    private fun BlockpitMovement.paidGaslessFee(): Boolean {
        val paid = (feeType as? TxFeeType.Gasless)?.fee ?: return false
        val paidAmount = paid.value ?: return false

        return isOutgoing &&
            assetKey == paid.contractAddress().orEmpty().lowercase() &&
            amount != null &&
            amount.compareTo(paidAmount) == 0
    }

    /**
     * An unstake burns the shares of the validator, a token of the validator's own address with no name and no decimals:
     * it is the receipt of the stake and no asset the address had, so it is no outgoing leg of the unstake.
     */
    private fun BlockpitMovement.isBurntReceipt(validator: String?): Boolean =
        validator != null && isOutgoing && assetKey == validator

    private fun TxAmount.contractAddress(): String? = (currency as? CryptoCurrency.Token)?.contractAddress

    private fun isTopUpOfOwnModule(): Boolean {
        val module = (type as? TxType.Yield.TopUp)?.moduleAddress ?: return false

        return outgoing.isNotEmpty() && outgoing.all { it.counterparty.equals(module, ignoreCase = true) }
    }

    private fun BlockpitLeg.toAmount() = BlockpitAmount(asset = asset, amount = amount)

    private fun BigDecimal?.isPositive(): Boolean = this != null && signum() > 0
}

/**
 * What a type says moved: [outgoing] left the address, [incoming] came to it, and [counterparty] is the other end.
 * A side the type does not have is `null`.
 */
private class TypeSides(val outgoing: TxAmount?, val incoming: TxAmount?, val counterparty: String? = null) {

    /** Something moved, and every amount that is named can be read and is not zero */
    fun isReadable(): Boolean {
        val sides = listOfNotNull(outgoing, incoming)

        return sides.isNotEmpty() && sides.all { it.value.let { value -> value != null && value.signum() > 0 } }
    }

    fun outgoingLeg(): BlockpitLeg? = outgoing?.toLeg(isOutgoing = true, counterparty = counterparty)

    fun incomingLeg(): BlockpitLeg? = incoming?.toLeg(isOutgoing = false, counterparty = counterparty)
}

private fun TxAmount.toLeg(isOutgoing: Boolean, counterparty: String?): BlockpitLeg? = value?.let { legAmount ->
    BlockpitLeg(
        asset = currency.symbol,
        amount = legAmount,
        isCoin = currency is CryptoCurrency.Coin,
        isOutgoing = isOutgoing,
        counterparty = counterparty,
        source = BlockpitLegSource.Type,
    )
}

/**
 * The sides of what a type names. A swap names both or none: one known side is no swap to write. The types that only
 * start something (an unstake, a restake, a vote, the setup of the yield module, an approval) move nothing to the
 * address at that moment, so what they hold is left to the legs.
 */
private fun typeSidesOf(type: TxType): TypeSides? = when (type) {
    is TxType.Transfer -> sidesOf(type)
    is TxType.ContractCall -> type.transfer?.let(::sidesOf)
    is TxType.Swap -> TypeSides(type.from, type.to).takeIf { type.from != null && type.to != null }
    is TxType.IncentiveClaim -> TypeSides(outgoing = null, incoming = type.reward)
    is TxType.AccountActivation -> TypeSides(outgoing = null, incoming = type.received, counterparty = type.sender)
    is TxType.Joint.Transfer -> TypeSides(type.amount, null, type.recipient)
    is TxType.Staking -> stakingSidesOf(type)
    is TxType.Yield -> yieldSidesOf(type)
    is TxType.Approve,
    TxType.FeePayment,
    -> null
}

private fun stakingSidesOf(type: TxType.Staking): TypeSides? = when (type) {
    is TxType.Staking.Stake -> TypeSides(type.amount, null, type.validatorAddress)
    is TxType.Staking.Withdraw -> TypeSides(null, type.amount, type.validatorAddress)
    is TxType.Staking.ClaimRewards -> TypeSides(outgoing = null, incoming = type.amount)
    is TxType.Staking.Unstake,
    is TxType.Staking.Restake,
    is TxType.Staking.Vote,
    -> null
}

private fun yieldSidesOf(type: TxType.Yield): TypeSides? = when (type) {
    is TxType.Yield.Deposit -> TypeSides(type.amount, null, type.moduleAddress)
    is TxType.Yield.TopUp -> TypeSides(type.amount, null, type.moduleAddress)
    is TxType.Yield.Exit -> TypeSides(null, type.amount, type.moduleAddress)
    is TxType.Yield.Withdraw -> TypeSides(null, type.amount, type.moduleAddress)
    is TxType.Yield.DeployModule,
    is TxType.Yield.InitToken,
    is TxType.Yield.ReactivateToken,
    -> null
}

private fun sidesOf(transfer: TxType.Transfer): TypeSides = if (transfer.isOutgoing) {
    TypeSides(outgoing = transfer.amount, incoming = null, counterparty = transfer.counterparty)
} else {
    TypeSides(outgoing = null, incoming = transfer.amount, counterparty = transfer.counterparty)
}