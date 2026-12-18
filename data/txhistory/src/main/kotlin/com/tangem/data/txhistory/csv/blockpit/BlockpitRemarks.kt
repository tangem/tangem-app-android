package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Assumed
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Understood
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Unclear
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import java.util.Locale

/**
 * What a reader has to know about one transaction beyond its type and fee, and how sure that is. A rule that matches
 * adds a line, so a transaction may get several; what the rules cannot place is marked as not understood.
 *
 * The type does the naming (see [BlockpitTypeLines]), so a remark does not repeat it. It says what the type cannot:
 * that the transaction failed, why the columns are empty, what the legs of a transaction with many of them were, and
 * what a tax reader may assume about the movement.
 */
internal class BlockpitRemarks {

    fun of(facts: BlockpitFacts, provider: String): List<BlockpitRemark> {
        val signer = buildList<BlockpitRemark> { notSignedByUs(facts) }
        val classification = buildList<BlockpitRemark> {
            failed(facts)
            contractCreation(facts)
            selfTransfer(facts)
            unreadableAmount(facts)
            foreignOutgoing(facts)
            legs(facts)
            guessedSwapColumns(facts)
            tokenOut(facts)
            coinOut(facts)
            incoming(facts)
            swapWithOneLeg(facts)
            spamToken(facts)
            approve(facts)
            protocolNote(facts)
            callWithoutMovement(facts)
            unknownCall(facts, provider)
        }
        val unmatched = buildList<BlockpitRemark> {
            val isPlain = facts.type is TxType.Transfer || facts.type is TxType.ContractCall
            if (classification.isEmpty() && isPlain) add(Unclear, BlockpitRemarkTexts.UNMATCHED)
        }

        val feeRow = buildList<BlockpitRemark> { feePayment(facts) }

        return signer + classification + unmatched + feeRow
    }

    /** What a reader needs on the row that holds a withdrawal from yield; the type and the fee are its first lines */
    fun ofYieldWithdrawalRow(): List<BlockpitRemark> = buildList<BlockpitRemark> {
        add(Understood, BlockpitRemarkTexts.YIELD_WITHDRAWAL_ROW)
        add(Assumed, BlockpitRemarkTexts.YIELD)
        add(Assumed, BlockpitRemarkTexts.DEFI_TRANSFER_HINT)
    }

    private fun MutableList<BlockpitRemark>.failed(f: BlockpitFacts) {
        if (f.isFailed) add(Understood, BlockpitRemarkTexts.FAILED)
    }

    private fun MutableList<BlockpitRemark>.contractCreation(f: BlockpitFacts) {
        if (f.isContractCreation && !f.isFailed) add(Understood, BlockpitRemarkTexts.CONTRACT_CREATION)
    }

    private fun MutableList<BlockpitRemark>.selfTransfer(f: BlockpitFacts) {
        if (f.isSelfTransfer) add(Assumed, BlockpitRemarkTexts.SELF_TRANSFER)
    }

    /** A gasless transaction has no `call` of ours either, but its fee line says who paid, so it needs no remark */
    private fun MutableList<BlockpitRemark>.notSignedByUs(f: BlockpitFacts) {
        if (!f.hasCall && f.feeType !is TxFeeType.Gasless) add(Understood, BlockpitRemarkTexts.NOT_SIGNED_BY_US)
    }

    private fun MutableList<BlockpitRemark>.unreadableAmount(f: BlockpitFacts) {
        if (f.hasUnreadableAmount) add(Unclear, BlockpitRemarkTexts.UNREADABLE_AMOUNT)
    }

    private fun MutableList<BlockpitRemark>.foreignOutgoing(f: BlockpitFacts) {
        if (!f.hasForeignOutgoing) return

        add(Assumed, BlockpitRemarkTexts.SPOOFED_OUTGOING, f.methodName ?: BlockpitRemarkTexts.NO_VALUE)
    }

    /**
     * Two legs are what a transfer with its gasless fee, or a swap, looks like; a transaction with more of them is one
     * somebody has to read, so every leg is listed with who it went to or came from. So are the legs the columns do not
     * show one by one: those of one asset that were added up, and those of several assets, which have a row each.
     */
    private fun MutableList<BlockpitRemark>.legs(f: BlockpitFacts) {
        val listed = describeLegs(f)

        val outgoingCount = f.outgoing.size
        val incomingCount = f.incoming.size
        val legsCount = f.recordLegs.size

        when {
            f.hasRowPerAsset -> add(Understood, BlockpitRemarkTexts.LEGS_SPLIT, outgoingCount, incomingCount, listed)
            legsCount > MAX_PLAIN_LEGS || f.isNetted ->
                add(Understood, BlockpitRemarkTexts.LEGS_OVERVIEW, legsCount, listed)
        }
    }

    /** The columns of a swap that is only a guess are as good as the guess */
    private fun MutableList<BlockpitRemark>.guessedSwapColumns(f: BlockpitFacts) {
        val swap = f.type as? TxType.Swap ?: return
        if (swap.isHeuristic && f.isFilledFromSwap) add(Assumed, BlockpitRemarkTexts.SWAP_GUESS_COLUMNS)
    }

    private fun MutableList<BlockpitRemark>.tokenOut(f: BlockpitFacts) {
        val out = f.onlyOutgoing?.takeIf { !it.isCoin } ?: return

        when (f.type) {
            is TxType.Transfer -> add(Understood, BlockpitRemarkTexts.TOKEN_OUT_TRANSFER, out.asset)
            is TxType.ContractCall -> {
                val method = f.methodName ?: BlockpitRemarkTexts.NO_VALUE
                add(Assumed, BlockpitRemarkTexts.TOKEN_OUT_OTHER, out.asset, method)
            }
            else -> Unit
        }
    }

    private fun MutableList<BlockpitRemark>.coinOut(f: BlockpitFacts) {
        val out = f.onlyOutgoing?.takeIf { it.isCoin } ?: return

        when (f.type) {
            is TxType.Transfer -> {
                add(Understood, BlockpitRemarkTexts.COIN_OUT_PLAIN, out.asset, out.counterparty.orEmpty().shorten())
                add(Assumed, BlockpitRemarkTexts.COIN_OUT_TAX)
            }
            is TxType.ContractCall ->
                add(Assumed, BlockpitRemarkTexts.COIN_OUT_CALL, out.asset, f.methodName ?: f.methodId.orEmpty())
            else -> Unit
        }
    }

    private fun MutableList<BlockpitRemark>.incoming(f: BlockpitFacts) {
        val inc = f.onlyIncoming ?: return
        val isPlain = f.type is TxType.Transfer || f.type is TxType.AccountActivation || f.type is TxType.ContractCall
        if (!isPlain) return

        add(Understood, BlockpitRemarkTexts.INCOMING, inc.asset, f.sender.orEmpty().shorten())
        add(Assumed, BlockpitRemarkTexts.INCOMING_TAX)
    }

    /** A swap shows one asset when the other one is a token that is not in the wallet, so no record names it */
    private fun MutableList<BlockpitRemark>.swapWithOneLeg(f: BlockpitFacts) {
        val isSwap = f.type is TxType.Swap || f.methodName?.startsWith(SWAP_NAME_PREFIX, ignoreCase = true) == true
        val hasBothSides = f.outgoing.isNotEmpty() && f.incoming.isNotEmpty()
        val isLegMissing = f.isSignedByUs && !f.isFailed && !hasBothSides

        if (isSwap && isLegMissing) add(Assumed, BlockpitRemarkTexts.SWAP_ONE_LEG)
    }

    private fun MutableList<BlockpitRemark>.spamToken(f: BlockpitFacts) {
        val suspicious = f.suspiciousToken ?: return

        add(Assumed, BlockpitRemarkTexts.SPAM_TOKEN, suspicious.symbol, suspicious.reputation)
    }

    private fun MutableList<BlockpitRemark>.approve(f: BlockpitFacts) {
        if (f.type is TxType.Approve && f.isSignedByUs && f.hasNoLegs) add(Understood, BlockpitRemarkTexts.APPROVE)
    }

    private fun MutableList<BlockpitRemark>.feePayment(f: BlockpitFacts) {
        if (f.isFeeRow) add(Understood, BlockpitRemarkTexts.FEE_PAYMENT_ROW)
    }

    /** What a tax reader may assume about a protocol operation; the type already says which one it is */
    private fun MutableList<BlockpitRemark>.protocolNote(f: BlockpitFacts) {
        val template = when (f.type) {
            is TxType.Staking.ClaimRewards, is TxType.IncentiveClaim -> BlockpitRemarkTexts.REWARD
            is TxType.Staking -> BlockpitRemarkTexts.STAKING
            is TxType.Yield -> BlockpitRemarkTexts.YIELD
            else -> return
        }

        add(Assumed, template)
        transferLabelHint(f)?.let { add(Assumed, it) }
    }

    /**
     * The way into a stake or into the yield module is a `Withdrawal` of the template and the way out is a `Deposit`,
     * as the template has no label for them: Blockpit asks to set the right one after the import.
     */
    private fun transferLabelHint(f: BlockpitFacts): String? {
        val isMovedInOrOut = f.label == BlockpitLabel.Withdrawal || f.label == BlockpitLabel.Deposit

        return when {
            !isMovedInOrOut -> null
            f.type is TxType.Staking.ClaimRewards -> null
            f.type is TxType.Staking -> BlockpitRemarkTexts.STAKE_TRANSFER_HINT
            f.type is TxType.Yield -> BlockpitRemarkTexts.DEFI_TRANSFER_HINT
            else -> null
        }
    }

    private fun MutableList<BlockpitRemark>.callWithoutMovement(f: BlockpitFacts) {
        val isSignedCall = f.type is TxType.ContractCall && f.isSignedByUs
        val hasNoMovement = f.hasNoLegs && !f.hasUnreadableAmount
        if (isEmpty() && isSignedCall && hasNoMovement) add(Assumed, BlockpitRemarkTexts.CALL_WITHOUT_MOVEMENT)
    }

    private fun MutableList<BlockpitRemark>.unknownCall(f: BlockpitFacts, provider: String) {
        val call = f.type as? TxType.ContractCall ?: return
        val methodId = call.methodId ?: return
        if (!f.isSignedByUs) return

        val name = call.methodName
        if (name != null) {
            add(Assumed, BlockpitRemarkTexts.METHOD_KNOWN_TO_PROVIDER, name, provider)
        } else {
            add(Unclear, BlockpitRemarkTexts.METHOD_UNKNOWN, methodId, provider)
        }
    }

    private fun describeLegs(f: BlockpitFacts): String {
        val listed = f.recordLegs.take(MAX_LISTED_LEGS)
            .joinToString(separator = ", ") { leg -> describe(leg, isFee = leg === f.feeLeg) }

        return listed + if (f.recordLegs.size > MAX_LISTED_LEGS) ", …" else ""
    }

    private fun describe(leg: BlockpitLeg, isFee: Boolean): String {
        val template = if (leg.isOutgoing) BlockpitRemarkTexts.LEG_OUT else BlockpitRemarkTexts.LEG_IN
        val counterparty = leg.counterparty?.shorten() ?: BlockpitRemarkTexts.NO_VALUE
        val mark = if (isFee) BlockpitRemarkTexts.LEG_FEE_MARK else ""

        return String.format(
            Locale.ROOT,
            template,
            BlockpitCsv.formatAmount(leg.amount),
            leg.asset,
            counterparty,
            leg.source.title,
            mark,
        )
    }

    private fun MutableList<BlockpitRemark>.add(certainty: BlockpitCertainty, template: String, vararg args: Any) {
        add(BlockpitRemark(certainty, String.format(Locale.ROOT, template, *args)))
    }

    private fun String.shorten(): String = BlockpitCsv.shortenAddress(this)

    private companion object {
        const val MAX_LISTED_LEGS = 8
        const val MAX_PLAIN_LEGS = 2
        const val SWAP_NAME_PREFIX = "swap"
    }
}