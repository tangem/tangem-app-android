package com.tangem.features.polymarket.impl.details.model

import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.features.polymarket.impl.common.isLiveForQuotes

internal fun PolymarketEvent.tracksLivePositions(isSportsEnabled: Boolean): Boolean =
    isSportsEnabled && cryptoWindow == null && isLiveForQuotes(game = null)

internal fun PolymarketMarket.quickOrderTitle(eventTitle: String): String =
    title.trim().ifEmpty { null } ?: groupItemTitle?.trim()?.ifEmpty { null } ?: eventTitle.trim()