package com.tangem.features.polymarket.impl.common.positions

import com.tangem.domain.polymarket.model.PolymarketMarket

internal fun Sequence<PolymarketMarket>.conditionIdsByAssetId(): Map<String, String> = buildMap {
    this@conditionIdsByAssetId.forEach { market ->
        val conditionId = market.conditionId ?: return@forEach
        market.outcomes.forEach { outcome -> put(outcome.assetId, conditionId) }
    }
}