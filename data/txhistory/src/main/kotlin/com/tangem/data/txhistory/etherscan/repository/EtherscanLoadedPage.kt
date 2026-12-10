package com.tangem.data.txhistory.etherscan.repository

/**
 * What one call of a `load…Page` method stored: the transactions of the page, newest first, and where the next page
 * starts.
 *
 * @property nextEndBlock `endBlock` of the next page, `null` when the list is exhausted
 */
internal data class EtherscanLoadedPage(
    val transactions: List<EtherscanLoadedTransaction>,
    val nextEndBlock: Long?,
) {

    /** The time of the oldest transaction of the page, `null` when the page has none */
    val oldestTimestampSeconds: Long?
        get() = transactions.minOfOrNull(EtherscanLoadedTransaction::timestampSeconds)
}

/**
 * A transaction of a stored page, as much of it as the loading needs.
 *
 * @property timestampSeconds Unix time of the block, as the explorer sends it: it has no time zone
 */
internal data class EtherscanLoadedTransaction(
    val hash: String,
    val blockNumber: Long,
    val timestampSeconds: Long,
)