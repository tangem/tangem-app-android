package com.tangem.domain.txhistory.models

/**
 * A window of the history, newest first. A page ends on a slot boundary, so a transaction is never split between two
 * pages.
 *
 * @property nextCursor where the next page starts, `null` on the last page
 */
data class SolanaTransactionsPage(
    val transactions: List<SolanaTransaction>,
    val nextCursor: SolanaHistoryCursor?,
)

/** Where a page starts: hand over the cursor of the previous page, `null` starts from the newest transaction */
data class SolanaHistoryCursor(val toSlot: Long)