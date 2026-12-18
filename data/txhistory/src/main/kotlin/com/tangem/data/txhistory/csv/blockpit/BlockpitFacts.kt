package com.tangem.data.txhistory.csv.blockpit

import com.tangem.blockchain.blockchains.ethereum.EthereumUtils
import com.tangem.data.txhistory.type.toComparableContract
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
 * @property assetKey tells one asset from another: two tokens can have one symbol
 * @property counterparty where the asset went when [isOutgoing], where it came from otherwise
 */
internal data class BlockpitLeg(
    val asset: String,
    val assetKey: String,
    val amount: BigDecimal,
    val isCoin: Boolean,
    val isOutgoing: Boolean,
    val counterparty: String?,
    val source: BlockpitLegSource,
)

/** What an asset column of a row holds: the asset and how much of it */
internal data class BlockpitAmount(val asset: String, val amount: BigDecimal)

/** What the label and the asset columns of one row hold */
internal data class BlockpitColumns(
    val label: BlockpitLabel,
    val outgoing: BlockpitAmount?,
    val incoming: BlockpitAmount?,
)

/**
 * What can be said about one transaction before deciding how to write it. A leg is a movement of an asset with an
 * amount: a failed transaction moves nothing, and a zero movement is no leg.
 *
 * The fee comes from [feeType], not from the legs. The leg that paid a gasless fee is the one leg that is not a
 * movement of the transaction itself, so it is left out of [outgoing] and kept apart in [feeLeg].
 *
 * The asset columns come from the type when it names what moved: the net of a transfer, the two sides of a swap, what
 * a stake, a deposit or a claim gave or got, however many legs the records show. An asset the type does not name has a
 * row of its own: the yield module pays out the coin and, in the same transaction, a token for the gasless fee. A type that names nothing (an
 * approval, a call of a contract nobody knows) leaves it to the legs: what each asset adds up to is what the transaction
 * did to the address, whatever the contract was. One asset each way, or one at all, is one row. More of them have a row
 * for each asset ([hasRowPerAsset]), as nothing says which one was given for which, and dropping them would leave the balance
 * of the report wrong.
 * A transaction that failed, a transfer to oneself, a leg that cannot be read and an outgoing leg nobody did for the
 * address leave the columns empty.
 *
 * The label of a row follows what its columns hold: both sides are a `Trade`, one side is a `Withdrawal` or a `Deposit`.
 * When no asset is in the columns and the address paid a fee, the fee is what the row is about: it is the outgoing
 * asset, the label is `Fee`, and the fee columns stay empty so that it is not counted twice. A transaction that has
 * nothing to label has no [rows].
 *
 * In a transaction nobody did for the address only the assets of the wallet have rows: spam sends a speck of a real
 * token to be noticed and its own made-up ones along with it.
 *
 * The rewards a stake paid out along with it ([TxType.Staking.Stake.reward]) are an income and the stake is not, so they
 * are not taken off what was staked: they have a row of their own, labelled as the rewards that are claimed.
 *
 * A withdrawal from the yield module that came with the type ([TxType.WithYieldWithdrawal]) is not in the columns of
 * the [rows], whose assets are what the address did with the funds. It moved the funds from the module to the address,
 * and the supply of the module was written as a `Withdrawal`, so [yieldWithdrawalAmount] is the incoming asset of a row
 * of its own.
 *
 * @param isWalletToken whether the contract is of a token of the wallet
 */
internal class BlockpitFacts(
    info: BlockpitInfo,
    val type: TxType,
    val feeType: TxFeeType,
    isWalletToken: (contract: String) -> Boolean = { true },
) {

    val hasCall: Boolean = info.hasCall
    val isSignedByUs: Boolean = info.isSignedByUs
    val isFailed: Boolean = info.isFailed
    val isContractCreation: Boolean = info.isContractCreation
    val isSelfTransfer: Boolean = info.isSelfTransfer
    val suspiciousToken: BlockpitInfo.SuspiciousToken? = info.suspiciousToken

    /**
     * One key for one asset, as the type finds the tokens of the wallet by their contracts. A leg names the contract as
     * the records of the provider do and the type as the wallet does, and on XDC they differ: the wallet writes `xdc`
     * where Etherscan writes `0x`.
     */
    private val keyOf: (contract: String) -> String =
        if (info.areContractsCaseSensitive) { contract -> contract } else String::toComparableContract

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
        val legs = movements.map { movement -> movement to movement.toLeg() }
        val transferLegs = legs
            .filter { (movement, _) -> movement !== feeMovement && !movement.isStakingReceipt() }
            .mapNotNull { it.second }

        hasUnreadableAmount = movements.any { it.amount == null && !it.isStakingReceipt() }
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

    /**
     * What the type names as moved, `null` when it names nothing or the transaction is not one to read it from. In
     * someone else's transaction the type can name a token that is not of the wallet, as a made-up token comes along with
     * a real one: then the legs, which hold the assets of the wallet only, fill the columns.
     */
    private val typeSides: TypeSides? = typeSidesOf(type)?.takeIf { sides ->
        !isFailed && !isSelfTransfer && !hasUnreadableAmount && !hasForeignOutgoing && sides.isReadable() &&
            (isAuthorizedByUs || sides.isOfWallet(isWalletToken))
    }

    /** The columns are filled from what the type names, not from the legs */
    val isFilledFromType: Boolean = typeSides != null

    /** The columns are filled from the sides of a swap, not from the legs */
    val isFilledFromSwap: Boolean = isFilledFromType && type is TxType.Swap

    /** What the yield module paid out to the address before the type did its part, a row of its own when it is known */
    private val yieldWithdrawal: TxAmount? = (type as? TxType.WithYieldWithdrawal)
        ?.yieldWithdrawal
        ?.amount
        ?.takeIf { !isFailed && !hasUnreadableAmount && !hasForeignOutgoing && it.value.isPositive() }

    val yieldWithdrawalAmount: BlockpitAmount? = yieldWithdrawal?.let { paid ->
        paid.value?.let { BlockpitAmount(asset = paid.currency.symbol, amount = it) }
    }

    private val areLegsReadable: Boolean = !isFailed && !hasUnreadableAmount && !hasForeignOutgoing

    private val stakeReward: TxAmount? = (type as? TxType.Staking.Stake)?.reward
        ?.takeIf { areLegsReadable && it.value.isPositive() }

    /**
     * What each asset of the legs adds up to. What is written elsewhere is taken out of it, so that the rows and the fee
     * together are what the legs add up to: the withdrawal from yield and the rewards of a stake, which have a row of
     * their own, and a gasless fee that several legs paid, as no one of them was told to be it.
     */
    private val netOfLegs: List<BlockpitLeg> = if (areLegsReadable) {
        val feeOfSeveralLegs = (feeType as? TxFeeType.Gasless)?.fee?.takeIf { feeLeg == null }
        val writtenElsewhere = listOfNotNull(
            yieldWithdrawal?.toLeg(isOutgoing = true, counterparty = null),
            stakeReward?.toLeg(isOutgoing = true, counterparty = null),
            feeOfSeveralLegs?.toLeg(isOutgoing = false, counterparty = null),
        )

        (outgoing + incoming)
            .filter { isAuthorizedByUs || it.isCoin || isWalletToken(it.assetKey) }
            .plus(writtenElsewhere)
            .net(keyOf)
    } else {
        emptyList()
    }

    /** What fills the columns when the type does not */
    private val netLegs: List<BlockpitLeg> = if (isFilledFromType) emptyList() else netOfLegs

    /** The assets that moved along with what the type names */
    private val unnamedLegs: List<BlockpitLeg> = typeSides?.amounts
        ?.mapTo(hashSetOf()) { keyOf(it.contract()) }
        ?.let { named -> netOfLegs.filterNot { keyOf(it.assetKey) in named } }
        .orEmpty()

    private val netOutgoing: BlockpitLeg? = netLegs.singleOrNull(BlockpitLeg::isOutgoing)
    private val netIncoming: BlockpitLeg? = netLegs.singleOrNull { !it.isOutgoing }

    /**
     * The assets do not fit the columns of one row: several went one way, or what came has the symbol of what left, and
     * Blockpit tells the assets by it.
     */
    private val isSplit: Boolean = netLegs.size > listOfNotNull(netOutgoing, netIncoming).size ||
        netOutgoing != null && netOutgoing.asset == netIncoming?.asset

    /** Several assets moved, and more than one row has them */
    val hasRowPerAsset: Boolean = isSplit || unnamedLegs.isNotEmpty()

    /** The columns do not show the legs one by one: some were added up or left out */
    val isNetted: Boolean = !isFilledFromType && areLegsReadable && netLegs.size < outgoing.size + incoming.size

    private val ownOutgoing: BlockpitLeg? = typeSides?.outgoingLeg() ?: netOutgoing.takeUnless { isSplit }
    private val ownIncoming: BlockpitLeg? = typeSides?.incomingLeg() ?: netIncoming.takeUnless { isSplit }

    private val paidFee: BlockpitAmount? = fee?.let { paid ->
        paid.value?.let { BlockpitAmount(asset = paid.currency.symbol, amount = it) }
    }

    /**
     * The fee is all the row says: a payment of a fee alone, or a transaction that moved no asset into the columns (a
     * failed one, an approval, a call that did nothing for the address) but cost the address a fee.
     */
    val isFeeRow: Boolean = paidFee != null &&
        (type == TxType.FeePayment || !isSplit && ownOutgoing == null && ownIncoming == null)

    /**
     * The rows of the transaction, without the one of the yield withdrawal. Of several the first one is of what left,
     * and of a token before the coin: the coin sent along with a token is mostly what the service takes for its work.
     */
    val rows: List<BlockpitColumns> = when {
        isFeeRow -> listOfNotNull(columnsOf(outgoing = paidFee, incoming = null))
        isSplit -> netLegs.toRows()
        else -> listOfNotNull(columnsOf(outgoing = ownOutgoing?.toAmount(), incoming = ownIncoming?.toAmount())) +
            unnamedLegs.toRows() + listOfNotNull(stakeRewardRow())
    }

    /** The fee columns of the first row: a row of the fee has it in the outgoing column, so they are empty for it */
    val feeAsset: String? = fee?.currency?.symbol.takeUnless { isFeeRow }
    val feeAmount: BigDecimal? = fee?.value.takeUnless { isFeeRow }

    /** The label of the first row, `null` when there is none */
    val label: BlockpitLabel? = rows.firstOrNull()?.label

    val hasNoLegs: Boolean = outgoing.isEmpty() && incoming.isEmpty()

    /** The one asset a transaction only sends, `null` for any other shape */
    val onlyOutgoing: BlockpitLeg? = ownOutgoing.takeIf { ownIncoming == null }

    /** The one asset a transaction only receives, `null` for any other shape */
    val onlyIncoming: BlockpitLeg? = ownIncoming.takeIf { ownOutgoing == null }

    /** Who sent what came in, as far as the records say */
    val sender: String? = info.sender

    private fun stakeRewardRow(): BlockpitColumns? = stakeReward?.let { reward ->
        BlockpitColumns(
            label = BlockpitLabel.Staking,
            outgoing = null,
            incoming = reward.toLeg(isOutgoing = false, counterparty = null)?.toAmount(),
        )
    }

    private fun List<BlockpitLeg>.toRows(): List<BlockpitColumns> =
        sortedWith(compareByDescending(BlockpitLeg::isOutgoing).thenBy(BlockpitLeg::isCoin)).mapNotNull { leg ->
            val amount = leg.toAmount()
            columnsOf(outgoing = amount.takeIf { leg.isOutgoing }, incoming = amount.takeUnless { leg.isOutgoing })
        }

    /** What the columns hold decides the label; `null` when they hold nothing, and then there is no row */
    private fun columnsOf(outgoing: BlockpitAmount?, incoming: BlockpitAmount?): BlockpitColumns? {
        val label = when {
            isFeeRow -> BlockpitLabel.Fee
            outgoing != null && incoming != null -> BlockpitLabel.Trade
            outgoing != null -> BlockpitLabel.Withdrawal
            incoming == null -> return null
            type is TxType.Staking.ClaimRewards -> BlockpitLabel.Staking
            type is TxType.IncentiveClaim -> BlockpitLabel.Interest
            else -> BlockpitLabel.Deposit
        }

        return BlockpitColumns(label = label, outgoing = outgoing, incoming = incoming)
    }

    /** The leg of the gasless fee is told by its asset and amount: the leg of an account does not name who it paid */
    private fun BlockpitMovement.paidGaslessFee(): Boolean {
        val paid = (feeType as? TxFeeType.Gasless)?.fee ?: return false
        val paidAmount = paid.value ?: return false

        return isOutgoing &&
            keyOf(assetKey) == keyOf(paid.contract()) &&
            amount != null &&
            amount.compareTo(paidAmount) == 0
    }

    /**
     * A stake mints receipts to the address, and an unstake or a restake burns them: the shares of the validator, the
     * votes they give. They are no assets, nobody can send or sell them, and the row of a stake is the staked coin
     * alone. So they are no legs whichever way they go: a burn without the mint would leave the report with less than
     * nothing of them. What a claim of rewards mints is the reward.
     */
    private fun BlockpitMovement.isStakingReceipt(): Boolean {
        if (type !is TxType.Staking || type is TxType.Staking.ClaimRewards || isCoin) return false
        val validator = (type as? TxType.Staking.Unstake)?.validatorAddress

        return counterparty.equals(EthereumUtils.ZERO_ADDRESS, ignoreCase = true) ||
            isOutgoing && assetKey.equals(validator, ignoreCase = true)
    }

    private fun isTopUpOfOwnModule(): Boolean {
        val module = (type as? TxType.Yield.TopUp)?.moduleAddress ?: return false

        return outgoing.isNotEmpty() && outgoing.all { it.counterparty.equals(module, ignoreCase = true) }
    }

    private fun BlockpitLeg.toAmount() = BlockpitAmount(asset = asset, amount = amount)
}

internal fun BigDecimal?.isPositive(): Boolean = this != null && signum() > 0

/** The contract of the token as the wallet writes it, nothing for the coin */
private fun TxAmount.contract(): String = (currency as? CryptoCurrency.Token)?.contractAddress.orEmpty()

/**
 * What each asset adds up to, in the order they first moved; an asset that all came back is left out. The counterparty
 * is the one address the legs of the resulting direction share, `null` when they went to or came from several.
 */
private fun List<BlockpitLeg>.net(keyOf: (contract: String) -> String): List<BlockpitLeg> =
    groupBy { keyOf(it.assetKey) }.values.mapNotNull { legs ->
        val net = legs.fold(BigDecimal.ZERO) { sum, leg -> if (leg.isOutgoing) sum - leg.amount else sum + leg.amount }
        val sameWay = legs.filter { it.isOutgoing == net.signum() < 0 }

        sameWay.firstOrNull()?.takeIf { net.signum() != 0 }?.copy(
            amount = net.abs(),
            counterparty = sameWay.distinctBy { it.counterparty?.lowercase() }.singleOrNull()?.counterparty,
        )
    }

/**
 * What a type says moved: [outgoing] left the address, [incoming] came to it, and [counterparty] is the other end.
 * A side the type does not have is `null`.
 */
private class TypeSides(val outgoing: TxAmount?, val incoming: TxAmount?, val counterparty: String? = null) {

    val amounts: List<TxAmount> = listOfNotNull(outgoing, incoming)

    /** Every asset named is the coin or a token of the wallet */
    fun isOfWallet(isWalletToken: (contract: String) -> Boolean): Boolean =
        amounts.all { it.currency is CryptoCurrency.Coin || isWalletToken(it.contract()) }

    /** Something moved, and every amount that is named can be read and is not zero */
    fun isReadable(): Boolean =
        amounts.isNotEmpty() && amounts.all { it.value.let { value -> value != null && value.signum() > 0 } }

    fun outgoingLeg(): BlockpitLeg? = outgoing?.toLeg(isOutgoing = true, counterparty = counterparty)

    fun incomingLeg(): BlockpitLeg? = incoming?.toLeg(isOutgoing = false, counterparty = counterparty)
}

private fun TxAmount.toLeg(isOutgoing: Boolean, counterparty: String?): BlockpitLeg? = value?.let { legAmount ->
    BlockpitLeg(
        asset = currency.symbol,
        assetKey = contract(),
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