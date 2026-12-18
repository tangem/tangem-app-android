package com.tangem.data.txhistory.type

import com.tangem.data.txhistory.xrp.converter.XrpCurrencyCode
import com.tangem.data.txhistory.xrp.converter.XrpWalletFlow
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.txhistory.models.XrpAmount
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import java.math.BigDecimal

/**
 * The rules for the transactions of the XRP Ledger. A payment names its sender and recipient, an exchange does not, so
 * what the account did is read from how its balances changed, see [XrpWalletFlow], and from the type of the
 * transaction. No address of an exchange or a bridge is known to the rules: a swap is told by what it did.
 *

 * - An `OfferCreate` the account signed that moved one asset out and another one in is a swap: the offer met others on
 *   the exchange of the ledger. So is a payment the account made to itself that did the same, which is how a payment
 *   with a `SendMax` converts.
 * - A transaction the account did not sign that filled one of its offers, and moved one asset out and another in, is a
 *   swap too, marked as a guess: the other side took the offer.
 * - A payment is a transfer, whatever the recipient did with it: a swap through a service that is off the ledger (an
 *   exchange, a bridge, a cross-chain provider) is two transfers on it, one to the service and one from it, and the
 *   ledger does not link them. A payment the account made in a currency that the recipient got converted is still the
 *   account's transfer: the conversion is told in the comment.
 * - The deletion of the account, the cashing of a check and the release of an escrow are transfers when they moved
 *   something for the account.
 * - Everything else is a contract call named after the type of the transaction: `TrustSet`, `OfferCancel`,
 *   `AccountSet`, the AMM and NFT transactions.
 * - The fee is the network's when the account signed the transaction, and nothing otherwise.
 */
internal class XrpRules(
    context: TxTypeContext,
    private val currencies: CurrencyResolver,
    private val reserve: BigDecimal?,
) {

    private val address = context.address
    private val coin = context.coin

    fun detect(transaction: XrpTransaction): TxTypeResult {
        val flow = XrpWalletFlow.of(transaction, address)

        return TxTypeResult(
            type = typeOf(transaction, flow),
            feeType = feeTypeOf(flow),
            status = if (flow.isFailed) TxStatus.Failed else TxStatus.Confirmed,
        )
    }

    private fun typeOf(tx: XrpTransaction, flow: XrpWalletFlow): TxType {
        val type = tx.transactionType

        return when {
            flow.isFailed -> failedTransferOf(tx, flow).takeIf { type == PAYMENT } ?: contractCall(type, flow)
            type == PAYMENT && flow.isAccountCreated -> activationOf(tx, flow)
            isOwnExchange(tx, flow) -> swapOf(flow, heuristic = null)
            isOwnOfferFilled(flow) -> swapOf(flow, heuristic = TxType.Swap.Heuristic(null, type ?: UNKNOWN_TYPE))
            type == PAYMENT -> transferOf(flow) ?: contractCall(type, flow)
            type in MOVING_TYPES && flow.hasMovement -> transferOf(flow) ?: contractCall(type, flow)
            else -> contractCall(type, flow)
        }
    }

    private fun isOwnExchange(tx: XrpTransaction, flow: XrpWalletFlow): Boolean {
        if (!flow.isSigner || !flow.isSwapShape) return false

        val isOfferCreate = tx.transactionType == OFFER_CREATE
        val isPaymentToItself = tx.transactionType == PAYMENT && tx.destination == address

        return isOfferCreate || isPaymentToItself
    }

    private fun isOwnOfferFilled(flow: XrpWalletFlow): Boolean = !flow.isSigner && flow.hasOwnOffer && flow.isSwapShape

    private fun contractCall(type: String?, flow: XrpWalletFlow) =
        TxType.ContractCall(methodId = null, methodName = type, transfer = transferOf(flow))

    /**
     * What moved for the account: its XRP, without the fee, or the one issued currency whose balance changed. `null`
     * when nothing moved or when several assets did.
     */
    private fun transferOf(flow: XrpWalletFlow): TxType.Transfer? {
        val xrp = flow.xrpChange.takeIf { it.signum() != 0 }?.let { change ->
            coin to Movement(change.abs(), change.signum() < 0, flow.xrpCounterparty)
        }
        val issued = flow.issuedChanges.map { change ->
            issuedToken(symbol = change.symbol, contract = change.contract) to
                Movement(change.amount.abs(), change.amount.signum() < 0, change.counterparty)
        }
        val (currency, movement) = (listOfNotNull(xrp) + issued).singleOrNull() ?: return null

        return netTransfer(currency, listOf(movement))
    }

    /**
     * A payment that failed moved nothing, so the transfer is the payment as it was sent: its amount, to the
     * destination when the account sent it and from the sender when it was to receive it.
     */
    private fun failedTransferOf(tx: XrpTransaction, flow: XrpWalletFlow): TxType.Transfer? {
        val sent = tx.amount ?: return null
        val currency = when (sent) {
            is XrpAmount.Xrp -> coin
            is XrpAmount.Issued -> issuedToken(
                symbol = XrpCurrencyCode.symbolOf(sent.currency),
                contract = XrpCurrencyCode.contractOf(sent.currency, sent.issuer),
            )
        }
        val counterparty = if (flow.isSigner) tx.destination else tx.account

        return netTransfer(currency, listOf(Movement(sent.value, flow.isSigner, counterparty)))
    }

    private fun issuedToken(symbol: String, contract: String) = currencies.tokenOf(
        SdkToken(name = symbol, symbol = symbol, contractAddress = contract, decimals = ISSUED_CURRENCY_DECIMALS),
    )

    /** The payment that created the account: what it brought, who sent it and the reserve the network holds back */
    private fun activationOf(tx: XrpTransaction, flow: XrpWalletFlow) = TxType.AccountActivation(
        received = TxAmount(currency = coin, value = flow.xrpChange.abs()),
        sender = tx.account,
        reserve = reserve?.let { TxAmount(currency = coin, value = it) },
    )

    private fun swapOf(flow: XrpWalletFlow, heuristic: TxType.Swap.Heuristic?): TxType.Swap {
        val sides = buildList {
            if (flow.xrpChange.signum() != 0) add(TxAmount(coin, flow.xrpChange.abs()) to flow.xrpChange)
            flow.issuedChanges.forEach { change ->
                val token = issuedToken(symbol = change.symbol, contract = change.contract)

                add(TxAmount(token, change.amount.abs()) to change.amount)
            }
        }

        return TxType.Swap(
            from = sides.singleOrNull { (_, change) -> change.signum() < 0 }?.first,
            to = sides.singleOrNull { (_, change) -> change.signum() > 0 }?.first,
            heuristic = heuristic,
        )
    }

    private fun feeTypeOf(flow: XrpWalletFlow): TxFeeType =
        if (flow.isSigner) TxFeeType.Network(fee = TxAmount(coin, flow.fee)) else TxFeeType.None

    private companion object {
        const val PAYMENT = "Payment"
        const val OFFER_CREATE = "OfferCreate"
        const val UNKNOWN_TYPE = "unknown"

        /**
         * An issued currency has no fixed number of decimals: the ledger keeps 15 significant digits, which is what
         * the app's tokens of the network are read with
         */
        const val ISSUED_CURRENCY_DECIMALS = 15

        val MOVING_TYPES = setOf("AccountDelete", "CheckCash", "EscrowFinish")
    }
}