package com.tangem.data.txhistory.blockbook.repository

/**
 * What one call of `loadTransactionsPage` stored: the transactions of the page, newest first, and the page to load
 * next.
 *
 * @property nextPage the page to ask for next, `null` when the list is exhausted
 */
internal data class BlockBookLoadedPage(
    val transactions: List<BlockBookLoadedTransaction>,
    val nextPage: Int?,
) {

    /** The time of the oldest transaction of the page, `null` when the page has none */
    val oldestTimestampSeconds: Long?
        get() = transactions.minOfOrNull(BlockBookLoadedTransaction::timestampSeconds)
}

/**
 * A transaction of a stored page, as much of it as the loading needs.
 *
 * @property timestampSeconds Unix time of the block: it has no time zone
 */
internal data class BlockBookLoadedTransaction(
    val txid: String,
    val blockHeight: Long,
    val timestampSeconds: Long,
)