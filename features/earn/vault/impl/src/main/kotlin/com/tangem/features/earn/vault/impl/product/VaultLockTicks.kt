package com.tangem.features.earn.vault.impl.product

import com.tangem.utils.time.CurrentTimeProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.Instant
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Re-maps the state on each minute boundary of the lock and at the unlock: the notice counts minutes and
 * Withdraw must enable without new data.
 */
internal class VaultLockTicks @Inject constructor(private val timeProvider: CurrentTimeProvider) {

    fun of(lockedUntil: Instant?): Flow<Unit> = flow {
        emit(Unit)
        if (lockedUntil == null) return@flow
        var remaining = lockedUntil - now()
        while (remaining.isPositive()) {
            delay(remaining.untilNextMinuteBoundary())
            emit(Unit)
            remaining = lockedUntil - now()
        }
    }

    private fun now(): Instant = Instant.fromEpochMilliseconds(timeProvider.nowMillis())

    /** A remainder of whole minutes waits a full minute, so the last tick lands on the unlock itself */
    private fun Duration.untilNextMinuteBoundary(): Duration =
        ((this - 1.milliseconds).inWholeMilliseconds % 1.minutes.inWholeMilliseconds + 1).milliseconds
}