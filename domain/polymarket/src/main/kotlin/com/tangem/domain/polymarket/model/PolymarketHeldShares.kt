package com.tangem.domain.polymarket.model

import java.math.BigDecimal
import java.time.Instant

data class PolymarketHeldShares(
    val id: PolymarketPositionId,
    val size: BigDecimal,
    val avgPrice: BigDecimal?,
    val curPrice: BigDecimal?,
)

data class PolymarketHeldSharesSnapshot(
    val shares: List<PolymarketHeldShares>,
    val fetchedAt: Map<String, Instant>,
)