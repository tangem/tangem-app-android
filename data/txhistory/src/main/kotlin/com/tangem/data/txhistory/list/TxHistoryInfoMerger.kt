package com.tangem.data.txhistory.list

import com.tangem.blockchain.common.isUTXO
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.OnrampTransaction
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.domain.txhistory.model.explorerHash
import com.tangem.domain.txhistory.model.identityKey
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Merges the on-chain pagination backbone with the express (swap/onramp) overlay into a single
 * timestamp-DESC timeline.
 *
 * Per express op:
 *  1. deterministic hash match (its [ExpressTx.matchHash] — `payin_hash`/`payout_hash` — against an on-chain hash);
 *  2. if that fails, a [heuristic fallback][matchesOnChainHeuristically] by direction + address + amount + time,
 *     scoped to the open [currency];
 *  3. as a last resort, the pay-in tx of a swap that pays out inside it ([sameTxPayoutHash]).
 *
 * The heuristic exists because the on-chain hash is not always returned by the provider — the payout leg's hash
 * is filled by status polling and may never arrive. Without it an incoming swap/onramp would surface twice: once
 * as the standalone express row and once as its BSDK leg. Matching them collapses the pair into one enriched row.
 *
 * Per outcome:
 *  - matched   → enrich: emit the express row carrying its on-chain leg ([expressLeg]); only *that* leg is collapsed
 *                into the row, not the whole hash.
 *  - unmatched → standalone row (status shown, no on-chain leg), except a terminal-but-unsuccessful incoming swap
 *                leg whose on-chain credit never arrived, which is hidden (see [isHiddenWhenUnmatched]) so it does not
 *                surface as a phantom incoming row. A successful (finished) incoming swap, the outgoing / refund side,
 *                and every onramp purchase are always kept so the user still sees their deals.
 *
 * Finished joint operations ([joint]) claim their relayer transaction by hash before any express op, and stay standalone
 * when it is not in the loaded page — a cancelled one never has it. A failed one carries it too, for the refund the Safe
 * paid. Only the transfer row is claimed: a hash holding nothing but the refund passes through as the fee row it is,
 * rather than standing for the transfer. A Yield Mode operation claims every row of its hash but the refund: the
 * deployment, the approval and the entry are steps of the one operation its chip stands for.
 *
 * Earn vault operations ([vault]) come next and claim *every* row under any of their hashes (the main tx, the
 * wrap/approve steps, the settlement) that a joint operation has not, carrying them as legs: one operation is one row.
 * Operations shown in another currency of the network ([EarnVaultOverlay.claimOnly]) still claim their rows here but
 * add none of their own, so a vault step never surfaces as a bare transfer.
 *
 * On-chain transactions no express op claimed pass through as [OnChainTx]. Claiming is per *tx identity*
 * ([identityKey]), not per hash: one on-chain hash can surface as several rows — the deal's payload and the events
 * kept out of it. Express rows are emitted before the pass-through ones and the sort is stable, so a row kept apart
 * from the merged one lands right below it — both carry the block's timestamp.
 *
 * @param currency the open currency: its [ExpressAsset.ID] scopes the heuristics to legs of this token (network +
 *  contract — replacing the per-leg token/network check, since [TxInfo] carries no network of its own), and its
 *  chain decides whether the pay-in amount tolerates a small UTXO fee/dust variance or must match exactly.
 */
internal fun mergeTxHistoryInfos(
    onChain: List<TxInfo>,
    express: List<ExpressTx>,
    currency: CryptoCurrency,
    joint: List<JointOperationTx> = emptyList(),
    vault: EarnVaultOverlay = EarnVaultOverlay.EMPTY,
): List<TxHistoryInfo> {
    val currencyAssetId: ExpressAsset.ID = ExpressAsset.ID(currency)
    val isUtxoNetwork: Boolean = currency.network.toBlockchain().isUTXO
    val onChainByHash: Map<String, List<TxInfo>> = onChain.groupBy { it.txHash.asHashKey() }
    val claimedKeys = mutableSetOf<String>()
    val result = mutableListOf<TxHistoryInfo>()

    // Phase 0 — a finished joint operation claims its relayer transaction by hash.
    joint.forEach { op ->
        val sameHash = op.operation.txHash
            ?.asHashKey()
            ?.let(onChainByHash::get)
            .orEmpty()
        val leg = op.claimLeg(sameHash = sameHash, claimedKeys = claimedKeys)
        result += if (leg != null) op.withTxInfo(OnChainTx.BSDK(leg)) else op
    }

    result += vault.claimLegs(onChainByHash, claimedKeys)

    // Phase 1 — deterministic hash match takes priority (payin_hash / payout_hash via ExpressTx.matchHash).
    val unmatched = mutableListOf<ExpressTx>()
    express.forEach { op ->
        val byHash = op.matchHash
            ?.asHashKey()
            ?.let(onChainByHash::get)
            ?.filter { it.identityKey() !in claimedKeys }
            ?.expressLeg(op)
        if (byHash != null) {
            result += op.withMatchedOnChain(OnChainTx.BSDK(byHash))
            claimedKeys += byHash.identityKey()
        } else {
            unmatched += op
        }
    }

    // Phase 2 — heuristic fallback for ops whose on-chain hash the provider never returned. On ties, the on-chain
    // tx closest in time to the deal creation wins (collision resolution).
    val unmatchedByHeuristic = mutableListOf<ExpressTx>()
    unmatched.forEach { op ->
        val candidate = onChain
            .filter { tx ->
                tx.identityKey() !in claimedKeys && op.matchesOnChainHeuristically(tx, currencyAssetId, isUtxoNetwork)
            }
            .minByOrNull { abs(it.timestampInMillis - op.createdAtMillis) }
        if (candidate != null) {
            result += op.withMatchedOnChain(OnChainTx.BSDK(candidate))
            claimedKeys += candidate.identityKey()
        } else {
            unmatchedByHeuristic += op
        }
    }

    // Phase 3 — a swap paid out inside its pay-in tx takes that tx, once nothing else could. Running after the
    // heuristic keeps a swap whose payout arrived in a tx of its own on that payout. An op that still finds no leg is
    // emitted standalone, unless it must be hidden (a terminal swap payout that never landed on-chain).
    unmatchedByHeuristic.forEach { op ->
        val leg = (op as? ExpressTx.Swap)?.sameTxPayoutHash()
            ?.asHashKey()
            ?.let(onChainByHash::get)
            ?.filter { it.identityKey() !in claimedKeys }
            ?.expressLeg(op)
        when {
            leg != null -> {
                result += op.withMatchedOnChain(OnChainTx.BSDK(leg))
                claimedKeys += leg.identityKey()
            }
            !op.isHiddenWhenUnmatched() -> result += op
        }
    }

    // Phase 4 — on-chain txs no express op claimed pass through, each row of a shared hash on its own.
    onChain.forEach { tx ->
        if (tx.identityKey() !in claimedKeys) result += OnChainTx.BSDK(tx)
    }

    return result.sortedByDescending(TxHistoryInfo::timestampMillis)
}

/**
 * TangemPay counterpart of [mergeTxHistoryInfos]: merges the TangemPay on-chain backbone with the
 * express overlay. Hash-based match only — the heuristic fallback is BSDK-specific (it relies on
 * [TxInfo] direction/addresses/amount) and TangemPay is not wired into the history end-to-end yet.
 *
 * TangemPay rows are matched by [OnChainTx.explorerHash] (the item's `transactionHash`) against the
 * express op's [ExpressTx.matchHash].
 *
 * WARNING: this hash-based match has NOT been validated against real TangemPay data yet — TangemPay is
 * not wired into the history end-to-end. Re-verify the hash semantics (which field carries the on-chain
 * hash, and that it lines up with the express payin/payout hash) when TangemPay is integrated for real.
 */
internal fun mergeTangemPay(onChain: List<OnChainTx.TangemPay>, express: List<ExpressTx>): List<TxHistoryInfo> {
    val onChainByHash = onChain.mapNotNull { tx -> tx.explorerHash?.let { it.asHashKey() to tx } }.toMap()
    val matchedHashes = mutableSetOf<String>()
    val result = mutableListOf<TxHistoryInfo>()

    express.forEach { op ->
        val matched = op.matchHash?.asHashKey()?.let(onChainByHash::get)
        if (matched != null) {
            result += op.withMatchedOnChain(matched)
            matched.explorerHash?.let { matchedHashes += it.asHashKey() }
        } else {
            result += op
        }
    }

    onChain.forEach { tx ->
        if (tx.explorerHash?.asHashKey() !in matchedHashes) {
            result += tx
        }
    }

    return result.sortedByDescending(TxHistoryInfo::timestampMillis)
}

/**
 * The shown rows carrying their legs, plus the late settlements that took a loaded one; the claim-only operations
 * take theirs out of the timeline.
 */
private fun EarnVaultOverlay.claimLegs(
    onChainByHash: Map<String, List<TxInfo>>,
    claimedKeys: MutableSet<String>,
): List<EarnVaultTx> {
    val rows = shown.map { row -> row.withClaimedLegs(onChainByHash, claimedKeys) }
    val settledRows = lateSettlements
        .map { row -> row.withClaimedLegs(onChainByHash, claimedKeys) }
        .filter { row -> row.legs.isNotEmpty() }
    claimOnly.forEach { operation -> operation.claimLegs(onChainByHash, claimedKeys) }
    return rows + settledRows
}

private fun EarnVaultTx.withClaimedLegs(
    onChainByHash: Map<String, List<TxInfo>>,
    claimedKeys: MutableSet<String>,
): EarnVaultTx = copy(legs = operation.claimLegs(onChainByHash, claimedKeys))

private fun EarnVaultOperation.claimLegs(
    onChainByHash: Map<String, List<TxInfo>>,
    claimedKeys: MutableSet<String>,
): List<OnChainTx.BSDK> = hashes.asSequence()
    .flatMap { hash -> onChainByHash[hash.asHashKey()].orEmpty() }
    .filter { claimedKeys.add(it.identityKey()) }
    .map(OnChainTx::BSDK)
    .toList()

/**
 * The row of the relayer transaction a joint operation carries, marking what it stands for as claimed. A transfer
 * claims its payload only. A Yield Mode operation claims every step — the deployment, the approval, the entry are the
 * one operation its chip stands for — but the refund, which stays the fee row it is.
 */
private fun JointOperationTx.claimLeg(sameHash: List<TxInfo>, claimedKeys: MutableSet<String>): TxInfo? = when (this) {
    is JointOperationTx.Transfer -> sameHash
        .firstOrNull { it.type.isDealPayload() }
        ?.takeIf { claimedKeys.add(it.identityKey()) }
    is JointOperationTx.Yield -> sameHash
        .filter { it.type !is TxInfo.TransactionType.GaslessFee && claimedKeys.add(it.identityKey()) }
        .firstOrNull()
}

/**
 * Which tx of this same-hash group is the express op's on-chain leg.
 *
 * One hash reaches the merge as several rows: the deal's payload, plus the events kept out of it because they carry a
 * meaning of their own (a yield withdrawal, a gasless fee — see `SdkTransactionHistoryItemConverter`). Only the
 * payload is the deal's leg; claiming a kept-apart row instead would swallow it into the express row and lose it from
 * the history. A group carrying nothing but the fee event (the payload is not part of the loaded page) falls back to
 * it — otherwise the op would lose its on-chain leg and surface as a standalone live row next to the fee it paid.
 * The incoming side of a swap prefers the credit over the call in the same hash that paid for it.
 */
private fun List<TxInfo>.expressLeg(op: ExpressTx): TxInfo? {
    val isIncomingSwap = op is ExpressTx.Swap && !op.isOutgoing
    val credit = if (isIncomingSwap) firstOrNull { !it.isOutgoing && it.type.isDealPayload() } else null
    return credit
        ?: firstOrNull { it.type.isDealPayload() }
        ?: firstOrNull { it.type is TxInfo.TransactionType.GaslessFee }
}

/**
 * Pay-in hash of the incoming side of a DEX swap within one network: it credits the `to` asset inside the tx that paid
 * in, and express returns no payout hash for it — a known payout hash names the payout tx, even one not loaded yet,
 * so the pay-in must not stand in for it. A DEX provider routed as a send (a transfer to its deposit address)
 * pays out in a tx of its own and carries a provider-side id, so it has none. A swap that ended unsuccessfully has none
 * either, so it is hidden as before.
 */
private fun ExpressTx.Swap.sameTxPayoutHash(): String? {
    val isDexProvider = provider?.type?.isDex() == true
    val isSameNetwork = tx.fromAsset.id.networkId.equals(tx.toAsset.id.networkId, ignoreCase = true)
    val isAtomic = isDexProvider && isSameNetwork && tx.externalTxId == null && tx.payoutHash == null
    return tx.payinHash.takeIf { !isOutgoing && isAtomic && !isHiddenWhenUnmatched() }
}

private fun TxInfo.TransactionType.isDealPayload(): Boolean = when (this) {
    is TxInfo.TransactionType.GaslessFee,
    is TxInfo.TransactionType.YieldSupply.Exit,
    is TxInfo.TransactionType.YieldSupply.Send,
    is TxInfo.TransactionType.AccountActivation,
    -> false
    else -> true
}

private fun ExpressTx.withMatchedOnChain(onChain: OnChainTx): ExpressTx = when (this) {
    is ExpressTx.Swap -> copy(txInfo = onChain)
    is ExpressTx.Onramp -> copy(txInfo = onChain)
}

/**
 * Whether an express op that matched no on-chain leg must be hidden instead of surfacing standalone.
 *
 * Only a *terminal-but-unsuccessful* incoming (payout) leg of a swap is hidden — one that ended in failure / refund /
 * expiry without ever landing on-chain (or landing somewhere we do not page); a standalone "You receive" row there
 * would be a phantom. A *successful* (finished) incoming swap is always kept even unmatched: the credit did arrive
 * and must be shown whether or not we could join it to an on-chain tx — the deciding case for the index-table
 * backbone, where there is no on-chain row to fall back to. The outgoing / refund side of a swap
 * ([ExpressTx.Swap.isOutgoing], viewed on the from-token screen — where a refund lands) and every onramp purchase are
 * always kept too.
 */
private fun ExpressTx.isHiddenWhenUnmatched(): Boolean = when (this) {
    is ExpressTx.Swap -> isTerminal && !tx.status.isFinished && !isOutgoing
    is ExpressTx.Onramp -> false
}

/**
 * Does the on-chain [onChainTx] look like the leg of this express op, when their hashes did not line up?
 *
 * Dispatches by op kind and viewed direction. The matched leg's asset must be the open currency ([currencyAssetId]) —
 * this replaces the per-leg `T.network == E.*_network && T.contract == E.*_contract` check ([TxInfo] itself carries
 * no network):
 *  - outgoing swap → the pay-in leg it sent;
 *  - refunded outgoing swap → the incoming refund of the `from` asset that lands on the same screen;
 *  - incoming swap → the payout leg it received (the case the missing payout hash breaks);
 *  - onramp → the payout leg it received.
 */
private fun ExpressTx.matchesOnChainHeuristically(
    onChainTx: TxInfo,
    currencyAssetId: ExpressAsset.ID,
    isUtxoNetwork: Boolean,
): Boolean = when (this) {
    is ExpressTx.Swap -> when {
        isOutgoing && !onChainTx.isOutgoing && tx.status == ExpressExchangeStatus.Refunded ->
            tx.matchesRefund(onChainTx, currencyAssetId)
        isOutgoing -> tx.matchesOutgoingPayin(onChainTx, currencyAssetId, isUtxoNetwork)
        else -> tx.matchesIncomingPayout(onChainTx, currencyAssetId)
    }
    is ExpressTx.Onramp -> tx.matchesOnrampPayout(onChainTx, currencyAssetId)
}

/**
 * Outgoing (pay-in) leg: the user sent the `from` asset to the provider deposit address. That address
 * ([ExchangeTransaction.payinAddress]) is a per-deal discriminator; the sender and amount confirm it. The amount is
 * matched exactly, allowing the small UTXO fee/dust variance ([OUTGOING_AMOUNT_TOLERANCE]) only on UTXO chains.
 */
private fun ExchangeTransaction.matchesOutgoingPayin(
    onChainTx: TxInfo,
    currencyAssetId: ExpressAsset.ID,
    isUtxoNetwork: Boolean,
): Boolean {
    if (!onChainTx.isOutgoing) return false
    if (!fromAsset.id.matchesAssetId(currencyAssetId)) return false
    if (onChainTx.destinationAddresses().none { it.matchesAddress(payinAddress) }) return false
    if (!isSentFromUser(onChainTx)) return false
    val tolerance = if (isUtxoNetwork) OUTGOING_AMOUNT_TOLERANCE else EXACT_AMOUNT_TOLERANCE
    return onChainTx.amount.matchesWithin(fromAmount, tolerance)
}

/**
 * Incoming (payout) leg: the `to` asset landed on the user's payout address. This is where the missing
 * payout hash bites, so address + amount + a 24h window carry the match; the sender must not be the user
 * (self-transfer exclusion). Amount matches the actual settled value exactly when known
 * ([ExchangeTransaction.toActualAmount]), otherwise the expected value within the slippage tolerance.
 */
private fun ExchangeTransaction.matchesIncomingPayout(onChainTx: TxInfo, currencyAssetId: ExpressAsset.ID): Boolean {
    if (onChainTx.isOutgoing) return false
    if (!toAsset.id.matchesAssetId(currencyAssetId)) return false
    if (onChainTx.destinationAddresses().none { it.matchesAddress(payoutAddress) }) return false
    if (isSentFromUser(onChainTx)) return false // self-transfer, not a provider payout
    if (!isWithinWindow(from = createdAtMillis, upperBase = createdAtMillis, ts = onChainTx.timestampInMillis)) {
        return false
    }
    return matchesIncomingAmount(onChainTx.amount, actual = toActualAmount, expected = toAmount)
}

/**
 * Refund leg: a refunded swap returns the `from` asset to the user as an incoming tx on the from-token
 * screen. Matched by direction + status + amount (within a wider tolerance for fees/volatility) + a window
 * that extends to `updatedAt + 24h`, since the refund is credited after the deal was last updated. When the refund
 * asset is known ([ExchangeTransaction.refundAssetId]) it must be the open currency.
 */
private fun ExchangeTransaction.matchesRefund(onChainTx: TxInfo, currencyAssetId: ExpressAsset.ID): Boolean {
    if (onChainTx.isOutgoing) return false
    val refundId = refundAssetId
    if (refundId != null && !refundId.matchesAssetId(currencyAssetId)) return false
    if (isSentFromUser(onChainTx)) return false // refund comes from the provider, not the user
    if (!isWithinWindow(from = createdAtMillis, upperBase = updatedAtMillis, ts = onChainTx.timestampInMillis)) {
        return false
    }
    return onChainTx.amount.matchesWithin(fromAmount, REFUND_AMOUNT_TOLERANCE)
}

/**
 * Onramp payout leg: bought crypto landed on the user's payout address. No `from` address to exclude
 * (the source is fiat), so address + amount + the 24h window carry the match.
 */
private fun OnrampTransaction.matchesOnrampPayout(onChainTx: TxInfo, currencyAssetId: ExpressAsset.ID): Boolean {
    if (onChainTx.isOutgoing) return false
    if (!toAsset.id.matchesAssetId(currencyAssetId)) return false
    if (onChainTx.destinationAddresses().none { it.matchesAddress(payoutAddress) }) return false
    if (!isWithinWindow(from = createdAtMillis, upperBase = createdAtMillis, ts = onChainTx.timestampInMillis)) {
        return false
    }
    return matchesIncomingAmount(onChainTx.amount, actual = toActualAmount, expected = toAmount)
}

/**
 * Amount match for an incoming leg: the [actual] settled amount matched exactly when known, otherwise the
 * [expected] amount within [INCOMING_SLIPPAGE_TOLERANCE]; no match when neither is known.
 */
private fun matchesIncomingAmount(txAmount: BigDecimal, actual: BigDecimal?, expected: BigDecimal?): Boolean = when {
    actual != null -> txAmount.matchesWithin(actual, EXACT_AMOUNT_TOLERANCE)
    expected != null -> txAmount.matchesWithin(expected, INCOMING_SLIPPAGE_TOLERANCE)
    else -> false
}

/** Whether this asset id is the open currency's asset (network id + contract), tolerant of EVM contract casing. */
private fun ExpressAsset.ID.matchesAssetId(other: ExpressAsset.ID): Boolean =
    networkId.equals(other.networkId, ignoreCase = true) &&
        contractAddress.equals(other.contractAddress, ignoreCase = true)

/** Relative-difference amount comparison: `|this - target| / |target| <= tolerance`. */
private fun BigDecimal.matchesWithin(target: BigDecimal, tolerance: BigDecimal): Boolean {
    if (target.signum() == 0) return signum() == 0
    val relativeDiff = (this - target).abs().divide(target.abs(), AMOUNT_SCALE, RoundingMode.HALF_UP)
    return relativeDiff <= tolerance
}

/** Inclusive time window `[from, upperBase + 24h]`. */
private fun isWithinWindow(from: Long, upperBase: Long, ts: Long): Boolean {
    val upperBound = upperBase + TIME_WINDOW_MILLIS
    return ts in from..upperBound
}

/**
 * Whether the on-chain tx was sent from the user's own `from` address — i.e. a self-transfer, not a
 * provider payout/refund.
 */
private fun ExchangeTransaction.isSentFromUser(onChainTx: TxInfo): Boolean {
    val from = fromAddress
    return onChainTx.sourceAddresses().any { it.matchesAddress(from) }
}

/**
 * Address equality tolerant of case: EVM addresses differ only by checksum casing, and other chains'
 * distinct addresses won't collide case-insensitively in practice.
 */
private fun String.matchesAddress(other: String): Boolean = equals(other, ignoreCase = true)

/**
 * Join key of an on-chain hash, tolerant of case: express returns `payin_hash`/`payout_hash` in whatever casing the
 * provider used (upper-case hex is common), while the blockchain SDK yields the same hash lower-case — compared
 * verbatim they never line up and the legs surface as two rows. Distinct hashes won't collide case-insensitively
 * in practice.
 *
 * Lookup only — the original casing is kept on the row itself, since [TxHistoryInfo.explorerHash] feeds explorer
 * URLs that may be case-sensitive.
 */
private fun String.asHashKey(): String = lowercase()

private fun TxInfo.sourceAddresses(): List<String> = when (val source = sourceType) {
    is TxInfo.SourceType.Single -> listOf(source.address)
    is TxInfo.SourceType.Multiple -> source.addresses
}

private fun TxInfo.destinationAddresses(): List<String> = when (val destination = destinationType) {
    is TxInfo.DestinationType.Single -> listOf(destination.addressType.address)
    is TxInfo.DestinationType.Multiple -> destination.addressTypes.map { it.address }
}

/** Scale used when computing relative amount differences. */
private const val AMOUNT_SCALE = 10

/** 24h credit/refund buffer for the incoming and refund time windows. */
private const val TIME_WINDOW_MILLIS = 86_400_000L

/** 0% — exact match, used for the pay-in amount off UTXO chains and for the confirmed actual settled amount. */
private val EXACT_AMOUNT_TOLERANCE = BigDecimal.ZERO

/** 0.1% — absorbs UTXO fee/dust variance on the pay-in amount (applied only on UTXO chains). */
private val OUTGOING_AMOUNT_TOLERANCE = BigDecimal("0.001")

/** 5% — payout slippage vs the expected `to` amount (used only when no actual amount is known). */
private val INCOMING_SLIPPAGE_TOLERANCE = BigDecimal("0.05")

/** 15% — fees + volatility on the refunded amount vs the original `from` amount. */
private val REFUND_AMOUNT_TOLERANCE = BigDecimal("0.15")