package com.tangem.domain.polymarket.model

import java.time.Duration
import java.time.Instant

private val PENDING_SETTLING_WINDOW: Duration = Duration.ofMinutes(10)

fun List<PolymarketSessionKey>.newestFor(address: String): PolymarketSessionKey? =
    filter { it.address.equals(address, ignoreCase = true) }.maxByOrNull { it.createdAt }

fun List<PolymarketSessionKey>.newestPerAddress(): List<PolymarketSessionKey> =
    groupBy { it.address.lowercase() }.values.map { records -> records.maxBy { it.createdAt } }

val PolymarketSessionKey.pendingSettlingEnd: Instant
    get() = createdAt.plus(PENDING_SETTLING_WINDOW)

fun PolymarketSessionKey.isSettlingAt(now: Instant): Boolean = when (status) {
    PolymarketSessionKeyStatus.REVOKING -> true
    PolymarketSessionKeyStatus.PENDING -> now < pendingSettlingEnd
    else -> false
}

fun List<PolymarketSessionKey>.hasSettlingChange(now: Instant, besides: Collection<String> = emptyList()): Boolean =
    newestPerAddress().any { key ->
        key.isSettlingAt(now) && besides.none { it.equals(key.address, ignoreCase = true) }
    }

fun List<PolymarketSessionKey>.nextPendingSettlingEnd(now: Instant): Instant? = newestPerAddress()
    .mapNotNull { key ->
        key.pendingSettlingEnd.takeIf { end -> key.status == PolymarketSessionKeyStatus.PENDING && end > now }
    }
    .minOrNull()