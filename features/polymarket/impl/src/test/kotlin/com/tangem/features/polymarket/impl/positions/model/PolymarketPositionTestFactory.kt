package com.tangem.features.polymarket.impl.positions.model

import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketClosedPositionStatus
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionResult
import com.tangem.domain.polymarket.model.PolymarketResolutionStatus
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Instant

internal fun createPolymarketPosition(
    assetId: String = "asset",
    outcome: String = "Yes",
    outcomeIndex: Int? = null,
    cashPnl: BigDecimal = BigDecimal("-0.0280"),
    percentPnl: BigDecimal = BigDecimal("-0.2800"),
    realizedPnl: BigDecimal = BigDecimal("12"),
    currentValue: BigDecimal = BigDecimal("9.9719"),
    result: PolymarketPositionResult? = null,
    resolutionStatus: PolymarketResolutionStatus = PolymarketResolutionStatus.OPEN,
    version: PolymarketMarketVersion? = PolymarketMarketVersion.V1,
): PolymarketPosition.Open = PolymarketPosition.Open(
    id = PolymarketPositionId(conditionId = "condition", assetId = assetId),
    title = "Will the event happen?",
    iconUrl = null,
    outcome = outcome,
    outcomeIndex = outcomeIndex,
    endDate = LocalDate.of(2027, 4, 30),
    avgPrice = BigDecimal("0.3559"),
    curPrice = BigDecimal("0.355"),
    realizedPnl = realizedPnl,
    marketId = "market",
    eventId = "event",
    eventTitle = "Event",
    size = BigDecimal("28.0898"),
    initialValue = BigDecimal("9.9999"),
    currentValue = currentValue,
    cashPnl = cashPnl,
    percentPnl = percentPnl,
    totalBought = BigDecimal("28.0898"),
    isRedeemable = false,
    isNegRisk = true,
    isAcceptingOrders = true,
    isLive = false,
    resolutionStatus = resolutionStatus,
    result = result,
    version = version,
)

internal fun createClosedPolymarketPosition(
    status: PolymarketClosedPositionStatus = PolymarketClosedPositionStatus.CLOSED,
    realizedPnl: BigDecimal = BigDecimal("12.40"),
    outcome: String = "Yes",
    outcomeIndex: Int? = null,
): PolymarketPosition.Closed = PolymarketPosition.Closed(
    id = PolymarketPositionId(conditionId = "condition", assetId = "asset"),
    title = "Will the event happen?",
    iconUrl = null,
    outcome = outcome,
    outcomeIndex = outcomeIndex,
    endDate = null,
    avgPrice = BigDecimal("0.50"),
    curPrice = BigDecimal.ZERO,
    realizedPnl = realizedPnl,
    totalBought = BigDecimal("100"),
    closedAt = Instant.parse("2026-09-08T10:00:00Z"),
    status = status,
)

internal fun createHeldShares(
    id: PolymarketPositionId = PolymarketPositionId(conditionId = "condition", assetId = "asset"),
    size: BigDecimal = BigDecimal.TEN,
    avgPrice: BigDecimal? = BigDecimal("0.1"),
    curPrice: BigDecimal? = BigDecimal("0.0997"),
) = PolymarketHeldShares(id = id, size = size, avgPrice = avgPrice, curPrice = curPrice)