package com.tangem.domain.polymarket

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The backend's clock. Crypto windows open and close by it, so countdowns and the order cut-off read the time here,
 * not from the device, whose clock can be set to anything.
 */
fun interface PolymarketServerClock {

    /** Backend time in epoch milliseconds; the device's own time until the first backend answer has been seen. */
    fun nowMillis(): Long
}

fun PolymarketServerClock.asClock(): Clock = ServerTimeClock(serverClock = this, zone = ZoneOffset.UTC)

private class ServerTimeClock(private val serverClock: PolymarketServerClock, private val zone: ZoneId) : Clock() {

    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = ServerTimeClock(serverClock = serverClock, zone = zone)

    override fun millis(): Long = serverClock.nowMillis()

    override fun instant(): Instant = Instant.ofEpochMilli(millis())
}