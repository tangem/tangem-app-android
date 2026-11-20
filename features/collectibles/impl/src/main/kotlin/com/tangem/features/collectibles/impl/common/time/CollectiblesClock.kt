package com.tangem.features.collectibles.impl.common.time

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** The current time, emitted again every [TICK] so countdowns move while nothing else on the screen changes. */
internal class CollectiblesClock @Inject constructor() {

    fun now(): Instant = Instant.now()

    fun ticks(): Flow<Instant> = flow {
        while (true) {
            emit(now())
            delay(TICK)
        }
    }

    private companion object {
        val TICK = 10.seconds
    }
}