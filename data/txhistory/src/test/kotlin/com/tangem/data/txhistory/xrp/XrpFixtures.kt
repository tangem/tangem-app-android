package com.tangem.data.txhistory.xrp

import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressTransaction
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAffectedNode
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAffectedNode.Kind

/** Transactions as the BSDK reads them from the node: amounts and ledger fields are the JSON the node sent */
internal object XrpFixtures {

    const val WALLET = "rJi7H7dvvMJgWFAfGS1DvDXV631oAPr7Wp"
    const val OTHER = "rKZwz6tzJkWvGZanBC4RJaF3YAwfUK4hmq"
    const val ISSUER = "rsoLo2S1kiGeCcn6hCUXVrCpGMWLrRrLZz"
    const val RIPPLE_SECONDS = 849_474_672L
    const val UNIX_MILLIS = (RIPPLE_SECONDS + 946_684_800L) * 1_000L
    private const val ZERO_ACCOUNT = "rrrrrrrrrrrrrrrrrrrrBZbvji"

    fun drops(value: String) = "\"$value\""

    fun issued(currency: String, issuer: String, value: String) =
        """{"currency":"$currency","issuer":"$issuer","value":"$value"}"""

    fun accountModified(account: String, before: String?, after: String) = XrpAffectedNode(
        kind = Kind.Modified,
        ledgerEntryType = "AccountRoot",
        ledgerIndex = "A0",
        newFields = null,
        previousFields = before?.let { """{"Balance":"$it","Sequence":4}""" } ?: """{"Sequence":4}""",
        finalFields = """{"Account":"$account","Balance":"$after","Flags":0,"Sequence":5}""",
    )

    fun accountCreated(account: String, balance: String) = XrpAffectedNode(
        kind = Kind.Created,
        ledgerEntryType = "AccountRoot",
        ledgerIndex = "A1",
        newFields = """{"Account":"$account","Balance":"$balance","Sequence":108701468}""",
        previousFields = null,
        finalFields = null,
    )

    fun accountDeleted(account: String, before: String, last: String) = XrpAffectedNode(
        kind = Kind.Deleted,
        ledgerEntryType = "AccountRoot",
        ledgerIndex = "A2",
        newFields = null,
        previousFields = """{"Balance":"$before"}""",
        finalFields = """{"Account":"$account","Balance":"$last"}""",
    )

    fun lineModified(low: String, high: String, currency: String, before: String?, after: String) = XrpAffectedNode(
        kind = Kind.Modified,
        ledgerEntryType = "RippleState",
        ledgerIndex = "B0",
        newFields = null,
        previousFields = before?.let { """{"Balance":${issued(currency, ZERO_ACCOUNT, it)}}""" } ?: "{}",
        finalFields = lineFields(low, high, currency, after),
    )

    fun lineCreated(low: String, high: String, currency: String, balance: String) = XrpAffectedNode(
        kind = Kind.Created,
        ledgerEntryType = "RippleState",
        ledgerIndex = "B1",
        newFields = lineFields(low, high, currency, balance),
        previousFields = null,
        finalFields = null,
    )

    fun lineDeleted(low: String, high: String, currency: String, before: String?, last: String) = XrpAffectedNode(
        kind = Kind.Deleted,
        ledgerEntryType = "RippleState",
        ledgerIndex = "B2",
        newFields = null,
        previousFields = before?.let { """{"Balance":${issued(currency, ZERO_ACCOUNT, it)}}""" },
        finalFields = lineFields(low, high, currency, last),
    )

    fun offer(kind: Kind, account: String) = XrpAffectedNode(
        kind = kind,
        ledgerEntryType = "Offer",
        ledgerIndex = "C0",
        newFields = """{"Account":"$account"}""".takeIf { kind == Kind.Created },
        previousFields = null,
        finalFields = """{"Account":"$account"}""".takeIf { kind != Kind.Created },
    )

    fun directory() = XrpAffectedNode(Kind.Modified, "DirectoryNode", "D0", null, null, """{"Owner":"$WALLET"}""")

    private fun lineFields(low: String, high: String, currency: String, balance: String) =
        """{"Balance":${issued(currency, ZERO_ACCOUNT, balance)},""" +
            """"HighLimit":${issued(currency, high, "0")},"LowLimit":${issued(currency, low, "100")}}"""

    @Suppress("LongParameterList")
    fun transaction(
        hash: String? = "HASH1",
        ledgerIndex: Long? = 100L,
        transactionIndex: Int? = 1,
        transactionType: String = "Payment",
        account: String = OTHER,
        destination: String? = WALLET,
        destinationTag: Long? = null,
        amount: String? = drops("1000000"),
        sendMax: String? = null,
        fee: String? = "10",
        result: String? = "tesSUCCESS",
        deliveredAmount: String? = null,
        serverDeliveredAmount: String? = null,
        date: Long? = RIPPLE_SECONDS,
        nodes: List<XrpAffectedNode> = emptyList(),
        isValidated: Boolean? = true,
    ) = XrpAddressTransaction(
        tx = XrpAddressTransaction.Tx(
            hash = hash,
            account = account,
            transactionType = transactionType,
            destination = destination,
            destinationTag = destinationTag,
            sourceTag = null,
            fee = fee,
            flags = 2_147_483_648L,
            sequence = 7L,
            date = date,
            ledgerIndex = ledgerIndex,
            amount = amount,
            sendMax = sendMax,
            deliverMin = null,
            takerGets = null,
            takerPays = null,
            limitAmount = null,
        ),
        meta = XrpAddressTransaction.Meta(
            transactionResult = result,
            transactionIndex = transactionIndex,
            serverDeliveredAmount = serverDeliveredAmount,
            deliveredAmount = deliveredAmount,
            parentBatchId = null,
            affectedNodes = nodes,
        ),
        isValidated = isValidated,
    )
}