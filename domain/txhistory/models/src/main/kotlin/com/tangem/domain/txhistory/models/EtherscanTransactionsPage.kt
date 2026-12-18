package com.tangem.domain.txhistory.models

/**
 * A window of the history, newest first. A page ends on a block boundary, so a transaction is never split between two
 * pages.
 *
 * @property transactions what the window holds; may be empty while there are more pages, when every record of the
 * window is one the converter leaves out
 * @property nextCursor where the next page starts, `null` on the last page
 */
data class EtherscanTransactionsPage(
    val transactions: List<EtherscanTransaction>,
    val nextCursor: EtherscanHistoryCursor?,
)

/** Where a page starts: hand over the cursor of the previous page, `null` starts from the newest transaction */
data class EtherscanHistoryCursor(val toBlock: Long)