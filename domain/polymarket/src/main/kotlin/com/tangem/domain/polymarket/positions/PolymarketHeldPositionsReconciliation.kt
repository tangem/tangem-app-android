package com.tangem.domain.polymarket.positions

import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketHeldSharesSnapshot
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderSide
import java.math.BigDecimal
import java.time.Instant

fun PolymarketHeldPositions.placing(order: PolymarketPlacedOrder): PolymarketHeldPositions {
    val id = PolymarketPositionId(conditionId = order.conditionId ?: return this, assetId = order.assetId)
    val held = shares[id]?.size
    val sizeBefore = held ?: BigDecimal.ZERO
    return when {
        order.side == PredictionOrderSide.SELL && order.fill == PolymarketPlacedOrder.Fill.Confirmed(true) -> {
            val soldSize = held ?: order.shares ?: return this
            copy(shares = shares - id, pendingIds = pendingIds - id, staleSizes = staleSizes.adding(id, soldSize))
        }
        order.side == PredictionOrderSide.SELL -> copy(staleSizes = staleSizes.adding(id, sizeBefore))
        else -> copy(
            staleSizes = staleSizes.adding(id, sizeBefore),
            pendingIds = if (order.fill != PolymarketPlacedOrder.Fill.Unconfirmed || held == null) {
                pendingIds + id
            } else {
                pendingIds
            },
        )
    }
}

fun PolymarketHeldPositions.applying(
    snapshot: PolymarketHeldSharesSnapshot,
    conditionIds: Set<String>,
): PolymarketHeldPositions {
    val fresh = conditionIds.filterNotTo(mutableSetOf()) { snapshot.isOlderThan(fetchedAt[it]) }
    if (fresh.isEmpty()) return this

    val answers = snapshot.shares.filter { it.id.conditionId in fresh }.associateBy { it.id }
    val known = (shares.keys + pendingIds + staleSizes.keys).filter { it.conditionId in fresh }
    val applied = (known + answers.keys).toSet().fold(this) { held, id -> held.answered(id, answers[id]) }
    val fetchedAt = snapshot.fetchedAt ?: return applied
    return applied.copy(fetchedAt = applied.fetchedAt + fresh.associateWith { fetchedAt })
}

fun PolymarketHeldPositions.expiring(id: PolymarketPositionId): PolymarketHeldPositions =
    copy(staleSizes = staleSizes - id)

fun PolymarketHeldPositions.settling(id: PolymarketPositionId): PolymarketHeldPositions =
    copy(staleSizes = staleSizes - id, pendingIds = pendingIds - id)

private fun PolymarketHeldPositions.answered(
    id: PolymarketPositionId,
    answer: PolymarketHeldShares?,
): PolymarketHeldPositions {
    val size = answer?.size ?: BigDecimal.ZERO
    if (staleSizes[id].orEmpty().any { it.compareTo(size) == 0 }) return this

    return copy(
        shares = if (answer == null) shares - id else shares + (id to answer),
        pendingIds = pendingIds - id,
        staleSizes = staleSizes - id,
    )
}

private fun PolymarketHeldSharesSnapshot.isOlderThan(applied: Instant?): Boolean {
    val fetchedAt = fetchedAt ?: return false
    return applied != null && fetchedAt < applied
}

private fun Map<PolymarketPositionId, Set<BigDecimal>>.adding(id: PolymarketPositionId, size: BigDecimal) =
    this + (id to this[id].orEmpty() + size)