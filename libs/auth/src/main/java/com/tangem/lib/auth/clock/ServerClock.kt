package com.tangem.lib.auth.clock

import com.tangem.lib.auth.AuthFeatureToggles
import com.tangem.utils.logging.TangemLogger
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The backend's clock, read from the `Date` header of its answers. The services reject a DPoP proof whose `iat` is too
 * far from their own time, and some devices keep a clock minutes away from it, so the session code takes time from here.
 *
 * A reading is pinned to [elapsedRealtimeMillis], a clock the user cannot set, so changing the device time by hand
 * afterwards does not move it. It lasts as long as the process, since that clock restarts with the device; until the
 * first reading the device time is all there is.
 */
internal class ServerClock(
    private val deviceClock: Clock,
    private val elapsedRealtimeMillis: () -> Long,
    private val authFeatureToggles: AuthFeatureToggles,
) : Clock {

    private val reading = AtomicReference<Reading?>()

    override fun now(): Instant {
        val reading = reading.get()
        if (reading == null || !authFeatureToggles.isServerTimeEnabled) return deviceClock.now()

        return reading.serverTime + (elapsedRealtimeMillis() - reading.elapsedRealtimeMillis).milliseconds
    }

    /** Takes the backend's time from an answer received just now. */
    fun sync(serverTime: Instant) {
        if (!authFeatureToggles.isServerTimeEnabled) return

        val next = Reading(
            serverTime = serverTime,
            elapsedRealtimeMillis = elapsedRealtimeMillis(),
            deviceClockOffset = serverTime - deviceClock.now(),
        )
        logOffset(previous = reading.getAndSet(next), next = next)
    }

    private fun logOffset(previous: Reading?, next: Reading) {
        val offsetChange = previous?.let { (next.deviceClockOffset - it.deviceClockOffset).absoluteValue }
        if (offsetChange == null || offsetChange >= OFFSET_CHANGE_TO_LOG) {
            TangemLogger.i("Backend clock is ${next.deviceClockOffset.inWholeSeconds} s off the device clock")
        }
    }

    private class Reading(
        val serverTime: Instant,
        val elapsedRealtimeMillis: Long,
        /** Backend time minus device time, kept only to tell the log when the device clock moves */
        val deviceClockOffset: Duration,
    )

    private companion object {
        val OFFSET_CHANGE_TO_LOG = 30.seconds
    }
}