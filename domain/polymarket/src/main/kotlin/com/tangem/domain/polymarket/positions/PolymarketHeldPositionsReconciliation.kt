package com.tangem.domain.polymarket.positions

import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketHeldSharesSnapshot
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderSide
import java.math.BigDecimal
import java.time.Instant

fun PolymarketHeldPositions.placing(order: PolymarketPlacedOrder, until: Instant): PolymarketHeldPositions {
    val id = PolymarketPositionId(conditionId = order.conditionId ?: return this, assetId = order.assetId)
    val held = shares[id]?.size
    val sizeBefore = held ?: BigDecimal.ZERO
    val isClosingSale = order.side == PredictionOrderSide.SELL &&
        order.fill == PolymarketPlacedOrder.Fill.Confirmed(isPositionClosed = true)
    val placed = if (isClosingSale) {
        val soldSize = held ?: order.shares ?: return this
        copy(shares = shares - id, pendingIds = pendingIds - id, staleSizes = staleSizes.adding(id, soldSize))
    } else {
        copy(
            staleSizes = staleSizes.adding(id, sizeBefore, BigDecimal.ZERO),
            pendingIds = if (order.awaitsConfirmation(isHeld = held != null)) pendingIds + id else pendingIds,
        )
    }
    val deadline = awaitedUntil[id]?.let { maxOf(it, until) } ?: until
    return placed.copy(awaitedUntil = awaitedUntil + (id to deadline))
}

fun PolymarketHeldPositions.applying(
    snapshot: PolymarketHeldSharesSnapshot,
    conditionIds: Set<String>,
): PolymarketHeldPositions {
    val fresh = conditionIds.filterNotTo(mutableSetOf()) { snapshot.fetchedAt[it].isOlderThan(fetchedAt[it]) }
    if (fresh.isEmpty()) return this

    val answers = snapshot.shares.filter { it.id.conditionId in fresh }.associateBy { it.id }
    val known = (shares.keys + pendingIds + staleSizes.keys).filter { it.conditionId in fresh }
    val applied = (known + answers.keys).toSet().fold(this) { held, id -> held.answered(id, answers[id]) }
    return applied.copy(fetchedAt = applied.fetchedAt + snapshot.fetchedAt.filterKeys { it in fresh })
}

fun PolymarketHeldPositions.expired(now: Instant): PolymarketHeldPositions = awaitedUntil
    .filterValues { deadline -> !deadline.isAfter(now) }
    .keys
    .fold(this) { held, id -> held.settling(id) }

fun PolymarketHeldPositions.settling(id: PolymarketPositionId): PolymarketHeldPositions =
    copy(staleSizes = staleSizes - id, pendingIds = pendingIds - id, awaitedUntil = awaitedUntil - id)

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
        awaitedUntil = awaitedUntil - id,
    )
}

private fun PolymarketPlacedOrder.awaitsConfirmation(isHeld: Boolean): Boolean = when (side) {
    PredictionOrderSide.BUY -> fill != PolymarketPlacedOrder.Fill.Unconfirmed || !isHeld
    PredictionOrderSide.SELL -> fill == PolymarketPlacedOrder.Fill.Unconfirmed && isHeld
}

private fun Instant?.isOlderThan(applied: Instant?): Boolean = this != null && applied != null && this < applied

private fun Map<PolymarketPositionId, Set<BigDecimal>>.adding(id: PolymarketPositionId, vararg sizes: BigDecimal) =
    this + (id to this[id].orEmpty() + sizes)