package com.tangem.tap.common.analytics.appsflyer

import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Holds the `tangem://` deep link of an AppsFlyer click until [AppsFlyerDeeplinkRouter] opens it. It lives in memory
 * only: a link that was not opened before the process died is dropped.
 */
@Singleton
class PendingAppsFlyerDeeplink(private val timeSource: TimeSource) {

    private val lastReceived = AtomicReference<Pair<String, TimeMark>?>(null)

    val uri: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    @Inject
    constructor() : this(timeSource = TimeSource.Monotonic)

    /** Puts [deeplink] in place of the pending one, unless it repeats the link received right before. */
    fun set(deeplink: String) {
        if (isRepeatedDelivery(deeplink)) {
            TangemLogger.i("AppsFlyer deep link is delivered again right after the same one, ignoring: $deeplink")
            return
        }

        TangemLogger.i("AppsFlyer deep link pending: $deeplink")
        uri.value = deeplink
    }

    /** Takes [deeplink] out. Returns `false` when it has already been taken or replaced. */
    fun consume(deeplink: String): Boolean = uri.compareAndSet(expect = deeplink, update = null)

    /**
     * Some apps open one link with two intents in a row (Telegram: a plain one and a Custom Tabs one), and each of
     * them is resolved by the AppsFlyer SDK, which must not open the screen twice.
     */
    private fun isRepeatedDelivery(deeplink: String): Boolean {
        val previous = lastReceived.getAndSet(deeplink to timeSource.markNow())

        return previous != null && previous.first == deeplink && previous.second.elapsedNow() < REPEATED_DELIVERY_WINDOW
    }

    private companion object {
        val REPEATED_DELIVERY_WINDOW = 1.seconds
    }
}