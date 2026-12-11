package com.tangem.data.txhistory.xrp

import com.tangem.domain.txhistory.models.XrpAmount
import com.tangem.domain.txhistory.models.XrpLedgerNode
import com.tangem.domain.txhistory.models.XrpLedgerNode.Kind
import com.tangem.domain.txhistory.models.XrpTransaction
import java.math.BigDecimal

/** Transactions of the domain model, built the way the ledger describes them */
internal object XrpModelFixtures {

    const val WALLET = "rJi7H7dvvMJgWFAfGS1DvDXV631oAPr7Wp"
    const val OTHER = "rKZwz6tzJkWvGZanBC4RJaF3YAwfUK4hmq"
    const val ISSUER = "rsoLo2S1kiGeCcn6hCUXVrCpGMWLrRrLZz"
    const val OTHER_ISSUER = "rhub8VRN55s94qWKDv6jmDy1pUykJzF3wq"
    const val TIME_MILLIS = 1_796_159_472_000L
    private const val XRP_DECIMALS = 6

    /** Amounts are compared with their scale, and the converter reads XRP with six decimals */
    fun xrp(value: String): BigDecimal = BigDecimal(value).setScale(XRP_DECIMALS)

    fun xrpAmount(value: String) = XrpAmount.Xrp(xrp(value))

    fun issuedAmount(currency: String, value: String, issuer: String = ISSUER) =
        XrpAmount.Issued(currency, issuer, xrp(value))

    fun account(kind: Kind, address: String, before: String, after: String) =
        XrpLedgerNode.AccountRoot(kind, address, balanceBefore = xrp(before), balanceAfter = xrp(after))

    fun accountModified(address: String, before: String, after: String) = account(Kind.Modified, address, before, after)

    /** A trust line of the wallet; the wallet is the low side unless [walletIsLow] is `false` */
    fun line(
        currency: String,
        before: String,
        after: String,
        issuer: String = ISSUER,
        walletIsLow: Boolean = true,
        kind: Kind = Kind.Modified,
    ) = XrpLedgerNode.RippleState(
        kind = kind,
        lowAccount = if (walletIsLow) WALLET else issuer,
        highAccount = if (walletIsLow) issuer else WALLET,
        currency = currency,
        balanceBefore = xrp(before),
        balanceAfter = xrp(after),
    )

    fun offer(kind: Kind = Kind.Modified) = XrpLedgerNode.Offer(kind, WALLET)

    @Suppress("LongParameterList")
    fun transaction(
        type: String? = "Payment",
        account: String = OTHER,
        destination: String? = WALLET,
        fee: String = "0.00001",
        result: String? = "tesSUCCESS",
        amount: XrpAmount? = null,
        sendMax: XrpAmount? = null,
        destinationTag: Long? = null,
        sourceTag: Long? = null,
        parentBatchId: String? = null,
        nodes: List<XrpLedgerNode> = emptyList(),
        hash: String = "HASH1",
    ) = XrpTransaction(
        hash = hash,
        ledgerIndex = 100L,
        transactionIndex = 1,
        timestampMillis = TIME_MILLIS,
        transactionType = type,
        account = account,
        destination = destination,
        destinationTag = destinationTag,
        sourceTag = sourceTag,
        fee = xrp(fee),
        flags = null,
        sequence = 7L,
        result = result,
        isValidated = true,
        amount = amount,
        sendMax = sendMax,
        deliverMin = null,
        deliveredAmount = null,
        takerGets = null,
        takerPays = null,
        limitAmount = null,
        parentBatchId = parentBatchId,
        nodes = nodes,
    )

    /** The wallet pays [amount] XRP and [fee] to [OTHER]: its own transaction */
    fun xrpSent(amount: String = "1", fee: String = "0.00001", before: String = "100"): XrpTransaction {
        val after = xrp(before) - xrp(amount) - xrp(fee)

        return transaction(
            account = WALLET,
            destination = OTHER,
            fee = fee,
            amount = xrpAmount(amount),
            nodes = listOf(accountModified(WALLET, before, after.toPlainString())),
        )
    }

    /** [OTHER] pays [amount] XRP to the wallet */
    fun xrpReceived(amount: String = "1", before: String = "100"): XrpTransaction = transaction(
        amount = xrpAmount(amount),
        nodes = listOf(accountModified(WALLET, before, (xrp(before) + xrp(amount)).toPlainString())),
    )
}