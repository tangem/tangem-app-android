package com.tangem.domain.polymarket.model

import java.math.BigDecimal
import java.time.Instant

data class PolymarketHeldPositions(
    val shares: Map<PolymarketPositionId, PolymarketHeldShares> = emptyMap(),
    val pendingIds: Set<PolymarketPositionId> = emptySet(),
    val staleSizes: Map<PolymarketPositionId, Set<BigDecimal>> = emptyMap(),
    val fetchedAt: Map<String, Instant> = emptyMap(),
) {

    fun restrictedTo(conditionIds: Set<String>): PolymarketHeldPositions = PolymarketHeldPositions(
        shares = shares.filterKeys { it.conditionId in conditionIds },
        pendingIds = pendingIds.filterTo(mutableSetOf()) { it.conditionId in conditionIds },
        staleSizes = staleSizes.filterKeys { it.conditionId in conditionIds },
        fetchedAt = fetchedAt.filterKeys { it in conditionIds },
    )
}