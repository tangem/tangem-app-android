package com.tangem.data.txhistory.xrp.converter

import com.tangem.data.txhistory.xrp.converter.XrpLedgerJson.issuedValue
import com.tangem.data.txhistory.xrp.converter.XrpLedgerJson.obj
import com.tangem.data.txhistory.xrp.converter.XrpLedgerJson.text
import com.tangem.data.txhistory.xrp.converter.XrpLedgerJson.toXrp
import com.tangem.domain.txhistory.models.XrpLedgerNode
import com.tangem.domain.txhistory.models.XrpTransaction
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpNodeEntity
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpTxEntity
import com.tangem.utils.converter.Converter
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/**
 * Puts the rows of a transaction together into an [XrpTransaction], newest first: by ledger, and inside a ledger by the
 * place in it.
 *
 * @param coinDecimals decimals of XRP: drops are read as XRP with them
 */
internal class XrpTransactionConverter(
    private val coinDecimals: Int,
) : Converter<XrpTransactionConverter.Rows, List<XrpTransaction>> {

    data class Rows(
        val transactions: List<XrpTxEntity>,
        val nodes: List<XrpNodeEntity>,
    )

    override fun convert(value: Rows): List<XrpTransaction> {
        val nodes = value.nodes.groupBy { it.hash }
        val ordered = value.transactions.sortedWith(
            compareByDescending<XrpTxEntity> { it.ledgerIndex }
                .thenByDescending { it.transactionIndex }
                .thenBy { it.hash },
        )

        return ordered.map { tx ->
            XrpTransaction(
                hash = tx.hash,
                ledgerIndex = tx.ledgerIndex,
                transactionIndex = tx.transactionIndex,
                timestampMillis = tx.dateRippleSeconds?.let(::toUnixMillis),
                transactionType = tx.transactionType,
                account = tx.account,
                destination = tx.destination,
                destinationTag = tx.destinationTag,
                sourceTag = tx.sourceTag,
                fee = (tx.feeDrops ?: 0L).toBigDecimal().movePointLeft(coinDecimals),
                flags = tx.flags,
                sequence = tx.sequence,
                result = tx.result,
                isValidated = tx.isValidated,
                amount = XrpLedgerJson.parseAmount(tx.amount, coinDecimals),
                sendMax = XrpLedgerJson.parseAmount(tx.sendMax, coinDecimals),
                deliverMin = XrpLedgerJson.parseAmount(tx.deliverMin, coinDecimals),
                deliveredAmount = XrpLedgerJson.parseAmount(tx.deliveredAmount, coinDecimals),
                takerGets = XrpLedgerJson.parseAmount(tx.takerGets, coinDecimals),
                takerPays = XrpLedgerJson.parseAmount(tx.takerPays, coinDecimals),
                limitAmount = XrpLedgerJson.parseAmount(tx.limitAmount, coinDecimals),
                parentBatchId = tx.parentBatchId,
                nodes = nodes[tx.hash].orEmpty().sortedBy { it.position }.mapNotNull { it.toNode() },
            )
        }
    }

    private fun toUnixMillis(rippleSeconds: Long): Long =
        TimeUnit.SECONDS.toMillis(rippleSeconds + RIPPLE_EPOCH_OFFSET_SECONDS)

    private fun XrpNodeEntity.toNode(): XrpLedgerNode? {
        val kind = runCatching { XrpLedgerNode.Kind.valueOf(kind) }.getOrNull() ?: return null
        val new = XrpLedgerJson.parseFields(newFields)
        val previous = XrpLedgerJson.parseFields(previousFields)
        val final = XrpLedgerJson.parseFields(finalFields)
        val current = if (kind == XrpLedgerNode.Kind.Created) new else final

        return when (entryType) {
            ACCOUNT_ROOT -> accountRoot(
                kind = kind,
                current = current,
                new = new,
                previous = previous,
                final = final,
            )
            RIPPLE_STATE -> rippleState(
                kind = kind,
                current = current,
                new = new,
                previous = previous,
                final = final,
            )
            OFFER -> current.text(ACCOUNT)?.let { XrpLedgerNode.Offer(kind, it) }
            else -> null
        }
    }

    private fun accountRoot(
        kind: XrpLedgerNode.Kind,
        current: Map<String, Any?>,
        new: Map<String, Any?>,
        previous: Map<String, Any?>,
        final: Map<String, Any?>,
    ): XrpLedgerNode? {
        val account = current.text(ACCOUNT) ?: return null
        val (before, after) = when (kind) {
            XrpLedgerNode.Kind.Created -> BigDecimal.ZERO to new[BALANCE].toXrp(coinDecimals)
            XrpLedgerNode.Kind.Deleted -> (previous[BALANCE] ?: final[BALANCE]).toXrp(coinDecimals) to BigDecimal.ZERO
            XrpLedgerNode.Kind.Modified -> {
                val after = final[BALANCE].toXrp(coinDecimals)

                (if (BALANCE in previous) previous[BALANCE].toXrp(coinDecimals) else after) to after
            }
        }

        return XrpLedgerNode.AccountRoot(kind = kind, account = account, balanceBefore = before, balanceAfter = after)
    }

    private fun rippleState(
        kind: XrpLedgerNode.Kind,
        current: Map<String, Any?>,
        new: Map<String, Any?>,
        previous: Map<String, Any?>,
        final: Map<String, Any?>,
    ): XrpLedgerNode? {
        val low = current.obj(LOW_LIMIT).text(ISSUER) ?: return null
        val high = current.obj(HIGH_LIMIT).text(ISSUER) ?: return null
        val currency = current.obj(BALANCE).text(CURRENCY) ?: return null
        val currentBalance = current.issuedValue(BALANCE) ?: return null

        val (before, after) = when (kind) {
            XrpLedgerNode.Kind.Created -> BigDecimal.ZERO to (new.issuedValue(BALANCE) ?: currentBalance)
            XrpLedgerNode.Kind.Deleted -> {
                val last = previous.issuedValue(BALANCE) ?: final.issuedValue(BALANCE) ?: currentBalance

                last to BigDecimal.ZERO
            }
            XrpLedgerNode.Kind.Modified -> (previous.issuedValue(BALANCE) ?: currentBalance) to currentBalance
        }

        return XrpLedgerNode.RippleState(
            kind = kind,
            lowAccount = low,
            highAccount = high,
            currency = currency,
            balanceBefore = before,
            balanceAfter = after,
        )
    }
}