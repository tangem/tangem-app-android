package com.tangem.domain.txhistory.models

import java.math.BigDecimal

/**
 * A transaction of the history of an XRP Ledger account as the node says it, put together from what was stored: the
 * transaction itself and what it did to the ledger objects of the account.
 *
 * Amounts of XRP are in whole XRP, the amounts of issued currencies as the node sends them. A failed transaction that
 * got into a ledger (`tec`) is in the history too: it paid its fee and moved nothing.
 *
 * @property hash the id of the transaction
 * @property ledgerIndex the ledger of the transaction
 * @property transactionIndex the place of the transaction in its ledger
 * @property timestampMillis the time of the ledger, `null` when the node did not know it
 * @property transactionType `Payment`, `TrustSet`, `OfferCreate`..., `null` when the node did not send it
 * @property account the sender: it signs the transaction and pays its fee
 * @property fee what the transaction paid, whoever paid it
 * @property result `tesSUCCESS`, or the code of what went wrong
 * @property isValidated the ledger of the transaction is validated, so the transaction is final
 * @property amount what a payment sends; for a payment with a `SendMax` the most it may deliver
 * @property sendMax the most a payment may spend
 * @property deliverMin the least a partial payment must deliver
 * @property deliveredAmount what a payment delivered in fact
 * @property takerGets what the owner of an offer sells
 * @property takerPays what the owner of an offer buys
 * @property limitAmount the trust line a `TrustSet` sets
 * @property parentBatchId the `Batch` transaction this one is a part of
 * @property nodes what the transaction did to the objects of the account that the history is of, in the order the
 * node lists them
 */
@Suppress("LongParameterList")
data class XrpTransaction(
    val hash: String,
    val ledgerIndex: Long,
    val transactionIndex: Int,
    val timestampMillis: Long?,
    val transactionType: String?,
    val account: String,
    val destination: String?,
    val destinationTag: Long?,
    val sourceTag: Long?,
    val fee: BigDecimal,
    val flags: Long?,
    val sequence: Long?,
    val result: String?,
    val isValidated: Boolean,
    val amount: XrpAmount?,
    val sendMax: XrpAmount?,
    val deliverMin: XrpAmount?,
    val deliveredAmount: XrpAmount?,
    val takerGets: XrpAmount?,
    val takerPays: XrpAmount?,
    val limitAmount: XrpAmount?,
    val parentBatchId: String?,
    val nodes: List<XrpLedgerNode>,
) {

    val isSuccessful: Boolean get() = result == SUCCESS

    private companion object {
        const val SUCCESS = "tesSUCCESS"
    }
}

/** An amount of the ledger: XRP, or a currency that an account issued */
sealed interface XrpAmount {

    val value: BigDecimal

    /** XRP, in whole XRP */
    data class Xrp(override val value: BigDecimal) : XrpAmount

    /**
     * An issued currency
     *
     * @property currency three characters, or 40 hex digits for a longer code
     * @property issuer the account that issued the currency
     */
    data class Issued(val currency: String, val issuer: String, override val value: BigDecimal) : XrpAmount
}

/**
 * An object of the ledger that a transaction changed and that belongs to the account of the history. Objects of other
 * accounts are not kept: what the account did to its own is all the history needs.
 */
sealed interface XrpLedgerNode {

    val kind: Kind

    enum class Kind { Created, Modified, Deleted }

    /**
     * The account itself, which holds its XRP.
     *

     * @property balanceAfter the XRP balance after it, zero when the transaction deleted the account
     */
    data class AccountRoot(
        override val kind: Kind,
        val account: String,
        val balanceBefore: BigDecimal,
        val balanceAfter: BigDecimal,
    ) : XrpLedgerNode

    /**
     * A trust line of the account: the balance of an issued currency with one issuer. The balance is stored as the line
     * records it, from the side of the account with the lower address: positive when the lower account holds the
     * currency, so [lowAccount] says which sign is the wallet's.
     *
     * @property currency three characters, or 40 hex digits for a longer code

     * @property balanceAfter the balance after it, zero when the transaction deleted the line
     */
    data class RippleState(
        override val kind: Kind,
        val lowAccount: String,
        val highAccount: String,
        val currency: String,
        val balanceBefore: BigDecimal,
        val balanceAfter: BigDecimal,
    ) : XrpLedgerNode

    /** An offer of the account on the exchange of the ledger: it was placed, filled in part, filled or removed */
    data class Offer(override val kind: Kind, val account: String) : XrpLedgerNode
}