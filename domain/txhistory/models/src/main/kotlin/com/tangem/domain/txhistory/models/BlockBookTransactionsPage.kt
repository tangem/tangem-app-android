package com.tangem.domain.txhistory.models

/**
 * A window of the history, newest first. A page ends on a block boundary, so a transaction is never split between two
 * pages.
 *
 * @property nextCursor where the next page starts, `null` on the last page
 */
data class BlockBookTransactionsPage(
    val transactions: List<BlockBookTransaction>,
    val nextCursor: BlockBookHistoryCursor?,
)

/** Where a page starts: hand over the cursor of the previous page, `null` starts from the newest transaction */
data class BlockBookHistoryCursor(val toBlockHeight: Long)