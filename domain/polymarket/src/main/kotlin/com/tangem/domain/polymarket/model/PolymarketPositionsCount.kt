package com.tangem.domain.polymarket.model

/**
 * Counts of open positions from `GET /api/predictions/v1/positions/count`.
 *
 * @property active open positions whose payout cannot be claimed yet
 * @property resolved open positions with `redeemable = true`, available to claim now
 * @property hasMore true when the wallet holds more open positions than the single-page cap (200)
 */
data class PolymarketPositionsCount(
    val active: Int,
    val resolved: Int,
    val hasMore: Boolean,
) {
    val isEmpty: Boolean get() = active == 0 && resolved == 0
}