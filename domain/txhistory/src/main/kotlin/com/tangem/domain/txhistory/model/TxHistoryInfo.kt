package com.tangem.domain.txhistory.model

import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.OnrampTransaction
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.tangempay.model.TangemPayTxHistoryItem

/**
 * A single row of the unified transaction history shown on the token-details screen.
 *
 * Origins merged into one timeline:
 *  - [OnChainTx] — a blockchain transaction (the pagination backbone).
 *  - [ExpressTx] — an exchange (swap) or onramp operation persisted by the express sync. It may be a
 *    standalone live row (no on-chain leg loaded yet) or enriched with its matched on-chain leg.
 *  - [JointOperationTx] — a finished joint account operation, standalone or enriched the same way.
 *  - [EarnVaultTx] — an earn vault operation, absorbing its on-chain transactions as [EarnVaultTx.legs].
 */
sealed interface TxHistoryInfo {

    /**
     * Stable identity of the row: the express `txId` for [ExpressTx], the on-chain [identityKey]
     * for [OnChainTx].
     */
    val txId: String

    /** Position of the row in the timeline (ms since epoch), used for the global timestamp-DESC sort. */
    val timestampMillis: Long
}

/**
 * A blockchain transaction row. Sealed over its origin so new on-chain sources can be added without
 * touching the merge/UI seam: today only [BSDK] (the blockchain-SDK history that backs pagination);
 * future sources (e.g. TangemPay, Gateway) join as sibling subtypes.
 */
sealed interface OnChainTx : TxHistoryInfo {

    /** On-chain tx surfaced by the blockchain SDK — the pagination backbone, wrapping a raw [TxInfo]. */
    data class BSDK(val txInfo: TxInfo) : OnChainTx {
        override val txId: String get() = txInfo.identityKey()
        override val timestampMillis: Long get() = txInfo.timestampInMillis
    }

    data class TangemPay(val txInfo: TangemPayTxHistoryItem) : OnChainTx {
        override val txId: String get() = txInfo.id
        override val timestampMillis: Long get() = txInfo.date.millis
    }

    // todo txHistory next step
    /*data class Gateway() : OnChainTx {
        override val txId: String get() = txInfo.id
        override val timestampMillis: Long get() = txInfo.date.millis
    }*/
}

/**
 * Cross-batch identity of a tx: `txHash` alone is not enough because one on-chain hash can surface as
 * several rows — the events kept out of the merged group (`SdkTransactionHistoryItemConverter` decides
 * which ones). Pinning the [TxInfo.type] and [TxInfo.destinationType] keeps those sibling rows apart while
 * still collapsing the same event seen twice — e.g. an Unconfirmed copy injected via `addRecentTransactions`
 * and a Confirmed copy that arrives in a later API batch.
 *
 * Single source of truth for tx identity, used both by [OnChainTx.BSDK.txId] and the on-chain de-duplication
 * in the history pipeline.
 */
fun TxInfo.identityKey(): String = "$txHash|$type|$destinationType"

/**
 * Hash of the matched on-chain leg, used to open the row in a block explorer; `null` when there is no
 * blockchain tx to link to — an [ExpressTx] whose on-chain leg has not matched yet. The express `txId`
 * must never stand in here: it is not an on-chain hash and would build a broken explorer URL.
 *
 * For an [ExpressTx] the matched leg's own hash wins over [ExpressTx.matchHash]: a leg matched by the
 * heuristic fallback (the provider never returned `payin_hash` / `payout_hash`) still has a hash to link to.
 */
val TxHistoryInfo.explorerHash: String?
    get() = when (this) {
        is OnChainTx.BSDK -> txInfo.txHash
        is OnChainTx.TangemPay -> when (val item = txInfo) {
            is TangemPayTxHistoryItem.Payment -> item.transactionHash
            is TangemPayTxHistoryItem.Collateral -> item.transactionHash
            is TangemPayTxHistoryItem.Spend,
            is TangemPayTxHistoryItem.Fee,
            -> null
        }
        is ExpressTx -> txInfo?.explorerHash ?: matchHash
        is JointOperationTx -> txInfo?.explorerHash ?: operation.txHash
        is EarnVaultTx -> mainLeg?.txInfo?.txHash ?: operation.txHash ?: legs.firstOrNull()?.txInfo?.txHash
    }

/**
 * Human-meaningful transaction id to copy/display: the on-chain hash for an [OnChainTx], the provider-side
 * [ExpressTx.externalTxId] otherwise — regardless of whether the deal is already matched to an on-chain leg. It is the
 * id the user quotes to the provider's support desk, which is why the express row names it after its operation
 * ("Swap ID" / "Onramp ID") instead of "Transaction ID". A DEX deal has no provider-side id, so the Tangem-side
 * [ExpressTx.txId] stands in — support finds the deal and every on-chain leg tied to it by that one. A
 * [JointOperationTx] that never reached the chain has no id to copy: its operation id is backend-internal.
 */
val TxHistoryInfo.idToCopy: String
    get() = when (this) {
        is OnChainTx.BSDK -> txInfo.txHash
        is OnChainTx.TangemPay -> explorerHash ?: txId
        is ExpressTx -> externalTxId?.takeIf(String::isNotBlank) ?: txId
        is JointOperationTx -> explorerHash.orEmpty()
        is EarnVaultTx -> explorerHash.orEmpty()
    }

/**
 * A history row backed by an express operation. It is a thin wrapper over the standalone express
 * model ([ExchangeTransaction] / [OnrampTransaction]), adding only the history-view concerns:
 * the matched on-chain leg ([txInfo]) and, for swaps, which side the viewed currency is on
 * ([Swap.isOutgoing]). Everything intrinsic to the deal is delegated to the wrapped model.
 */
sealed interface ExpressTx : TxHistoryInfo {

    override val txId: String

    /** Creation timestamp (ms). Used as the row position while there is no matched on-chain leg. */
    val createdAtMillis: Long

    /**
     * Hash that joins this express op to its on-chain leg:
     * `payinHash` for outgoing (this currency is the swap's `from`), `payoutHash` otherwise.
     */
    val matchHash: String?

    /** Matched on-chain leg; `null` while it has not loaded yet (standalone live row). */
    val txInfo: OnChainTx?

    /** Provider behind this op, resolved from the local providers table by `providerId`; `null` if unknown. */
    val provider: ExpressProvider?

    /**
     * Provider's page for this deal (tracking / refund / KYC), surfaced as the "Go to provider" CTA on the
     * failed / verification terminals; `null` when the provider supplies no such link.
     */
    val externalTxUrl: String?

    /**
     * Provider-side id of this deal; `null` when the provider supplies none (a DEX swap has no provider desk behind
     * it). It identifies the deal on the provider's side — their tracking page, the rating key — and is what the user
     * copies and shares, see [idToCopy].
     */
    val externalTxId: String?

    /** Whether the deal reached a final state. Delegates to the wrapped model's typed status. */
    val isTerminal: Boolean

    override val timestampMillis: Long get() = txInfo?.timestampMillis ?: createdAtMillis

    data class Swap(
        val tx: ExchangeTransaction,
        /** Whether the viewed currency is the swap's `from` (pay-in) side. */
        val isOutgoing: Boolean,
        override val txInfo: OnChainTx?,
    ) : ExpressTx {
        override val txId: String get() = tx.txId
        override val createdAtMillis: Long get() = tx.createdAtMillis
        override val matchHash: String? get() = if (isOutgoing) tx.payinHash else tx.payoutHash
        override val provider: ExpressProvider? get() = tx.provider
        override val externalTxUrl: String? get() = tx.externalTxUrl
        override val externalTxId: String? get() = tx.externalTxId
        override val isTerminal: Boolean get() = tx.status.isTerminal
    }

    data class Onramp(
        val tx: OnrampTransaction,
        override val txInfo: OnChainTx?,
    ) : ExpressTx {
        override val txId: String get() = tx.txId
        override val createdAtMillis: Long get() = tx.createdAtMillis
        override val matchHash: String? get() = tx.payoutHash
        override val provider: ExpressProvider? get() = tx.provider
        override val externalTxUrl: String? get() = tx.externalTxUrl
        override val externalTxId: String? get() = tx.externalTxId
        override val isTerminal: Boolean get() = tx.status.isTerminal
    }
}

/**
 * A history row backed by a finished joint account operation over the viewed currency. Its votes live only on the
 * backend, so the row exists even when the chain has nothing to show: a cancelled operation, or a failure before the
 * chain. Once the relayer transaction is in the loaded page it is matched by [FinishedJointOperation.txHash] and
 * carried as [txInfo] for the block time and fee only: a mined relayer transaction does not mean the operation went
 * through, [FinishedJointOperation.status] does.
 *
 * Sealed over what the Safe transaction did, so a cell that reads a recipient or an amount cannot be handed a Yield
 * Mode operation by mistake.
 */
sealed interface JointOperationTx : TxHistoryInfo {

    val operation: FinishedJointOperation
    val txInfo: OnChainTx?

    override val txId: String get() = operation.operationId
    override val timestampMillis: Long get() = txInfo?.timestampMillis ?: operation.finishedAtMillis

    fun withTxInfo(txInfo: OnChainTx): JointOperationTx

    /** @property transfer what the operation moved, decoded from its Safe transaction */
    data class Transfer(
        override val operation: FinishedJointOperation,
        val transfer: JointOperationTransfer,
        override val txInfo: OnChainTx?,
    ) : JointOperationTx {
        override fun withTxInfo(txInfo: OnChainTx): JointOperationTx = copy(txInfo = txInfo)
    }

    /** @property yield the Yield Mode operation over the viewed token, decoded from its Safe transaction */
    data class Yield(
        override val operation: FinishedJointOperation,
        val yield: JointOperationYield,
        override val txInfo: OnChainTx?,
    ) : JointOperationTx {
        override fun withTxInfo(txInfo: OnChainTx): JointOperationTx = copy(txInfo = txInfo)
    }
}

/**
 * A history row backed by an earn vault operation of the viewed currency. The operation comes from the backend, so
 * the row exists before the chain shows anything. Every loaded on-chain transaction of the operation (the main one,
 * approvals, the settlement) is absorbed into [legs] instead of appearing as its own row.
 */
data class EarnVaultTx(
    val operation: EarnVaultOperation,
    val isIncoming: Boolean,
    val legs: List<OnChainTx.BSDK>,
) : TxHistoryInfo {

    val mainLeg: OnChainTx.BSDK?
        get() = legs.firstOrNull { it.txInfo.txHash.equals(operation.txHash, ignoreCase = true) }

    override val txId: String get() = operation.id
    /**
     * In the wrapped-token history a queued withdrawal holds only its settlement leg, so the row is dated at the
     * payout it shows, not at the submission days earlier.
     */
    override val timestampMillis: Long
        get() = (mainLeg ?: legs.firstOrNull())?.timestampMillis ?: operation.submittedAtMillis
}