package com.tangem.features.polymarket.impl.common.positions

import com.tangem.domain.polymarket.model.PolymarketPosition
import java.math.BigDecimal

internal data class PolymarketHeldOutcomes(
    val positions: Map<String, PolymarketPosition.Open> = emptyMap(),
    val confirming: Set<String> = emptySet(),
    val bestBids: Map<String, BigDecimal> = emptyMap(),
) {

    fun hasPrediction(assetId: String): Boolean = assetId in confirming || assetId in positions

    fun retainOutcomes(assetIds: Set<String>): PolymarketHeldOutcomes = copy(
        positions = positions.filterKeys(assetIds::contains),
        confirming = confirming.intersect(assetIds),
        bestBids = bestBids.filterKeys(assetIds::contains),
    )
}