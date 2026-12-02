package com.tangem.domain.polymarket

import kotlinx.coroutines.test.TestCoroutineScheduler
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

internal class SchedulerClock(
    private val scheduler: TestCoroutineScheduler,
    private val start: Instant = Instant.EPOCH,
) : Clock() {

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = start.plusMillis(scheduler.currentTime)
}