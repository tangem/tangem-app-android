package com.tangem.data.txhistory.xrp.converter

import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAddressTransaction
import com.tangem.blockchain.transactionhistory.blockchains.xrp.XrpAffectedNode
import com.tangem.data.txhistory.xrp.converter.XrpLedgerJson.obj
import com.tangem.data.txhistory.xrp.converter.XrpLedgerJson.text
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpNodeEntity
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpTxEntity
import com.tangem.utils.logging.TangemLogger

/** A transaction as the tables hold it: the row of the transaction and the rows of its objects of the account */
internal data class XrpTxRows(
    val tx: XrpTxEntity,
    val nodes: List<XrpNodeEntity>,
)

internal const val ACCOUNT_ROOT = "AccountRoot"
internal const val RIPPLE_STATE = "RippleState"
internal const val OFFER = "Offer"

internal const val ACCOUNT = "Account"
internal const val LOW_LIMIT = "LowLimit"
internal const val HIGH_LIMIT = "HighLimit"
internal const val BALANCE = "Balance"

/**
 * A transaction is stored as the node sent it. It is `null` here when the node sent no hash or no ledger for it:
 * without them it cannot be placed in the history.
 *
 * Of the objects the transaction changed only those of [address] are stored: a transaction of a busy exchange touches
 * hundreds of objects of other accounts, and none of them says anything about this one.
 *
 * @param address the account the history is loaded for: it keys the rows
 */
internal fun XrpAddressTransaction.toRows(blockchain: String, address: String): XrpTxRows? {
    val hash = tx.hash ?: return null
    val ledgerIndex = tx.ledgerIndex ?: return null

    return XrpTxRows(
        tx = XrpTxEntity(
            blockchain = blockchain,
            address = address,
            hash = hash,
            ledgerIndex = ledgerIndex,
            transactionIndex = meta?.transactionIndex ?: 0,
            dateRippleSeconds = tx.date,
            transactionType = tx.transactionType,
            account = tx.account,
            destination = tx.destination,
            destinationTag = tx.destinationTag,
            sourceTag = tx.sourceTag,
            feeDrops = tx.fee?.toLongOrNull(),
            flags = tx.flags,
            sequence = tx.sequence,
            result = meta?.transactionResult,
            isValidated = isValidated == true,
            amount = tx.amount,
            sendMax = tx.sendMax,
            deliverMin = tx.deliverMin,
            deliveredAmount = meta?.deliveredAmount ?: meta?.serverDeliveredAmount,
            takerGets = tx.takerGets,
            takerPays = tx.takerPays,
            limitAmount = tx.limitAmount,
            parentBatchId = meta?.parentBatchId,
        ),
        nodes = meta?.affectedNodes.orEmpty().mapIndexedNotNull { position, node ->
            node.toEntity(blockchain = blockchain, address = address, hash = hash, position = position)
        },
    )
}

/** Every transaction of the page that the node sent whole; the others are left out and logged */
internal fun List<XrpAddressTransaction>.toRows(blockchain: String, address: String): List<XrpTxRows> {
    val rows = mapNotNull { it.toRows(blockchain = blockchain, address = address) }
    val unreadableCount = size - rows.size
    if (unreadableCount > 0) {
        TangemLogger.e("XRP: $unreadableCount transactions came without a hash or a ledger and are not stored")
    }
    return rows
}

private fun XrpAffectedNode.toEntity(blockchain: String, address: String, hash: String, position: Int): XrpNodeEntity? {
    val entryType = ledgerEntryType ?: return null
    if (!isOf(entryType, address)) return null

    return XrpNodeEntity(
        blockchain = blockchain,
        address = address,
        hash = hash,
        position = position,
        kind = kind.name,
        entryType = entryType,
        ledgerObjectIndex = ledgerIndex,
        newFields = newFields,
        previousFields = previousFields,
        finalFields = finalFields,
    )
}

/** An account and its offers name their owner, a trust line names both of its sides */
private fun XrpAffectedNode.isOf(entryType: String, address: String): Boolean {
    val fields = XrpLedgerJson.parseFields(if (kind == XrpAffectedNode.Kind.Created) newFields else finalFields)

    return when (entryType) {
        ACCOUNT_ROOT, OFFER -> fields.text(ACCOUNT) == address
        RIPPLE_STATE -> address in listOf(fields.obj(LOW_LIMIT).text(ISSUER), fields.obj(HIGH_LIMIT).text(ISSUER))
        else -> false
    }
}