package com.tangem.data.txhistory.xrp.converter

import com.tangem.domain.txhistory.models.XrpLedgerNode
import com.tangem.domain.txhistory.models.XrpTransaction
import java.math.BigDecimal

/**
 * What an XRP Ledger transaction did to one account, read from what it did to the objects of that account: how its XRP
 * balance and the balances of its trust lines changed.
 *
 * A payment names its sender and recipient, but an exchange does not: an offer that was filled moved assets between
 * accounts that never signed anything for each other. The change of the balances is what the account got or gave.
 *
 * @property isSigner the account signed the transaction, so it paid its fee
 * @property isFailed the transaction is in the ledger with an error: only the fee moved
 * @property fee what the transaction paid, whoever paid it
 * @property xrpChange how the XRP balance changed, without the fee the account paid
 * @property xrpCounterparty who the XRP went to or came from, `null` when it is not one account
 * @property issuedChanges how the balances of the trust lines changed, one entry for each issued currency that did
 * @property hasOwnOffer an offer of the account took part: it was placed, filled or removed

 * @property isParty the account signed the transaction, received its payment or had a balance changed
 */
@Suppress("LongParameterList")
internal class XrpWalletFlow private constructor(
    val isSigner: Boolean,
    val isFailed: Boolean,
    val fee: BigDecimal,
    val xrpChange: BigDecimal,
    val xrpCounterparty: String?,
    val issuedChanges: List<IssuedChange>,
    val hasOwnOffer: Boolean,
    val isAccountCreated: Boolean,
    private val isRecipient: Boolean,
) {

    /**
     * @property currency three characters, or 40 hex digits for a longer code
     * @property issuer the account that issued the currency
     * @property amount how much the account gained, negative when it lost
     * @property counterparty who the asset went to or came from, `null` when it is not one account
     */
    data class IssuedChange(
        val currency: String,
        val issuer: String,
        val amount: BigDecimal,
        val counterparty: String?,
    ) {

        val contract: String get() = XrpCurrencyCode.contractOf(currency, issuer)
        val symbol: String get() = XrpCurrencyCode.symbolOf(currency)
    }

    val hasMovement: Boolean = xrpChange.signum() != 0 || issuedChanges.isNotEmpty()

    val isParty: Boolean = isSigner || isRecipient || hasMovement

    val outgoingCount: Int = issuedChanges.count { it.amount.signum() < 0 } + if (xrpChange.signum() < 0) 1 else 0

    val incomingCount: Int = issuedChanges.count { it.amount.signum() > 0 } + if (xrpChange.signum() > 0) 1 else 0

    /** The account gave exactly one asset and received exactly one other: what an exchange looks like */
    val isSwapShape: Boolean = !isFailed && outgoingCount == 1 && incomingCount == 1

    companion object {

        fun of(tx: XrpTransaction, address: String): XrpWalletFlow {
            val isSigner = tx.account == address
            val isFailed = !tx.isSuccessful
            val xrpChange = if (isFailed) BigDecimal.ZERO else tx.xrpChangeWithoutFee(address, isSigner)
            val issued = if (isFailed) emptyList() else tx.issuedChanges(address)

            return XrpWalletFlow(
                isSigner = isSigner,
                isFailed = isFailed,
                fee = tx.fee,
                xrpChange = xrpChange,
                xrpCounterparty = tx.counterpartyOf(address, isOutgoing = xrpChange.signum() < 0)
                    .takeIf { xrpChange.signum() != 0 },
                issuedChanges = issued,
                hasOwnOffer = tx.nodes.any { it is XrpLedgerNode.Offer },
                isAccountCreated = tx.nodes.any {
                    it is XrpLedgerNode.AccountRoot && it.kind == XrpLedgerNode.Kind.Created
                },
                isRecipient = tx.destination == address,
            )
        }

        private fun XrpTransaction.xrpChangeWithoutFee(address: String, isSigner: Boolean): BigDecimal {
            val change = nodes.filterIsInstance<XrpLedgerNode.AccountRoot>()
                .filter { it.account == address }
                .fold(BigDecimal.ZERO) { sum, node -> sum + node.balanceAfter - node.balanceBefore }

            return if (isSigner) change + fee else change
        }

        private fun XrpTransaction.issuedChanges(address: String): List<IssuedChange> = nodes
            .filterIsInstance<XrpLedgerNode.RippleState>()
            .filter { address == it.lowAccount || address == it.highAccount }
            .groupBy { it.currency to if (address == it.lowAccount) it.highAccount else it.lowAccount }
            .mapNotNull { (key, lines) ->
                val (currency, issuer) = key
                val amount = lines.fold(BigDecimal.ZERO) { sum, line ->
                    val sign = if (address == line.lowAccount) 1 else -1

                    sum + (line.balanceAfter - line.balanceBefore).multiply(BigDecimal(sign))
                }

                IssuedChange(currency = currency, issuer = issuer, amount = amount, counterparty = null)
                    .takeIf { amount.signum() != 0 }
                    ?.copy(counterparty = counterpartyOf(address, isOutgoing = amount.signum() < 0))
            }

        /** What a payment names: the recipient of what left the account, the sender of what came to it */
        private fun XrpTransaction.counterpartyOf(address: String, isOutgoing: Boolean): String? =
            (if (isOutgoing) destination else account)?.takeIf { it != address }
    }
}