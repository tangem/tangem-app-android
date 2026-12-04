package com.tangem.domain.polymarket

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest
import java.time.Clock
import java.time.Duration
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
fun <T> Flow<T>.tickingAtBoundaries(
    clock: Clock,
    nextBoundary: (value: T, now: Instant) -> Instant?,
): Flow<Pair<T, Instant>> = transformLatest { value ->
    var now = clock.instant()
    while (true) {
        emit(value to now)
        val boundary = nextBoundary(value, now) ?: break
        delay(Duration.between(now, boundary).toMillis())
        now = boundary
    }
}