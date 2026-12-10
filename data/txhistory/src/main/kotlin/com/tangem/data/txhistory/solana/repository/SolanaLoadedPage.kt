package com.tangem.data.txhistory.solana.repository

/**
 * What one call of `loadTransactionsPage` stored: the transactions of the page, newest first, and the token of the
 * page to load next.
 *
 * @property nextPaginationToken the token of the page to ask for next, `null` when the list is exhausted
 */
internal data class SolanaLoadedPage(
    val transactions: List<SolanaLoadedTransaction>,
    val nextPaginationToken: String?,
)

/**
 * A transaction of a stored page, as much of it as the loading needs.
 *
 * @property timestampSeconds Unix time of the block, `null` when the node did not know it
 */
internal data class SolanaLoadedTransaction(
    val signature: String,
    val slot: Long,
    val timestampSeconds: Long?,
)