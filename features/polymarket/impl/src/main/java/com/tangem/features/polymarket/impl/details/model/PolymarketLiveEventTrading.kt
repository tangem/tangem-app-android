package com.tangem.features.polymarket.impl.details.model

import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.features.polymarket.impl.common.isLiveForQuotes

internal fun PolymarketEvent.tracksLivePositions(isSportsEnabled: Boolean): Boolean =
    isSportsEnabled && cryptoWindow == null && isLiveForQuotes(game = null)

internal fun PolymarketEvent.tradableAssetIds(): Set<String> = markets.asSequence()
    .filter { (it.status == PolymarketStatus.ACTIVE || it.status == PolymarketStatus.UNKNOWN) && it.isAcceptingOrders }
    .flatMap { it.outcomes.asSequence() }
    .map { it.assetId }
    .filter(String::isNotBlank)
    .toSet()

internal fun PolymarketMarket.quickOrderTitle(eventTitle: String): String =
    title.trim().ifEmpty { null } ?: groupItemTitle?.trim()?.ifEmpty { null } ?: eventTitle.trim()