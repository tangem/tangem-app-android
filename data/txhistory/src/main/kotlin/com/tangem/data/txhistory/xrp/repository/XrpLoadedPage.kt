package com.tangem.data.txhistory.xrp.repository

/**
 * What one call of `loadTransactionsPage` stored: the transactions of the page, newest first, and the marker of the
 * page to load next.
 *
 * @property nextMarker the marker to ask for the next page with, `null` when the list is exhausted
 */
internal data class XrpLoadedPage(
    val transactions: List<XrpLoadedTransaction>,
    val nextMarker: String?,
) {

    /** The time of the oldest transaction of the page, `null` when the page has none */
    val oldestTimestampSeconds: Long?
        get() = transactions.mapNotNull(XrpLoadedTransaction::timestampSeconds).minOrNull()
}

/**
 * A transaction of a stored page, as much of it as the loading needs.
 *
 * @property timestampSeconds Unix time of the ledger: it has no time zone; `null` when the node did not send it
 */
internal data class XrpLoadedTransaction(
    val hash: String,
    val ledgerIndex: Long,
    val timestampSeconds: Long?,
)