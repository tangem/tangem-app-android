package com.tangem.domain.earn.vault.models

import kotlinx.datetime.Instant
import java.math.BigDecimal

/**
 * @property unavailable markets the last read could not get: the address may hold a position there, so a missing item
 * is not "no position"; a position known before stays in [items], marked stale
 */
data class EarnVaultPositions(
    val items: List<EarnVaultPosition>,
    val unavailable: Set<EarnVaultMarketId>,
)

/**
 * Amounts are in the market token.
 *
 * @property wrappedOwed   the wrapped token vault flows left in the wallet, capped at its balance
 * @property isStale       every figure but [earned] is the last known one
 * @property isEarnedStale [earned] is the last known one; always true with [isStale]
 */
data class EarnVaultPosition(
    val marketId: EarnVaultMarketId,
    val balance: BigDecimal,
    val pendingWithdraw: BigDecimal,
    val earned: BigDecimal,
    val wrappedOwed: BigDecimal,
    val unitsLockedUntil: Instant?,
    val asOf: Instant,
    val isStale: Boolean,
    val isEarnedStale: Boolean,
)