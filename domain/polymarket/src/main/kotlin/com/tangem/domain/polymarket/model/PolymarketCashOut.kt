package com.tangem.domain.polymarket.model

fun PolymarketHeldShares.canCashOut(market: PolymarketMarket): Boolean =
    size.signum() > 0 && market.isAcceptingOrders && market.outcomes.any { it.assetId == id.assetId }