package com.tangem.tap.routing.utils

import android.net.Uri
import com.tangem.features.tangempay.deeplink.TangemPayMainDeepLinkHandler
import com.tangem.utils.logging.TangemLogger
import dagger.hilt.android.scopes.ActivityScoped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Receives deep links and keeps the last one until [RootDeepLinkDispatcher] takes it. */
@ActivityScoped
internal class DeepLinkFactory(private val timeSource: TimeSource) {

    private var lastReceived: Pair<Uri, TimeMark>? = null

    val parkedDeepLink: StateFlow<ParkedDeepLink?>
        field = MutableStateFlow<ParkedDeepLink?>(null)

    @Inject
    constructor() : this(timeSource = TimeSource.Monotonic)

    /**
     * Parks [deeplinkUri] in place of the previously parked one.
     *
     * [source] decides the outcome when no handler matches — see [DeeplinkSource]. It defaults to
     * [DeeplinkSource.External], the conservative option, which drops an unroutable URI.
     */
    fun handleDeeplink(
        deeplinkUri: Uri,
        coroutineScope: CoroutineScope,
        isFromOnNewIntent: Boolean,
        source: DeeplinkSource = DeeplinkSource.External,
    ) {
        if (source == DeeplinkSource.External && TangemPayMainDeepLinkHandler.canHandle(deeplinkUri)) {
            TangemLogger.i("Tangem Pay main deep link is openable only from push")
            return
        }

        if (isRepeatedDelivery(deeplinkUri)) {
            TangemLogger.i("Deep link is delivered again right after the same one, ignoring: $deeplinkUri")
            return
        }

        TangemLogger.i(
            """
                Received deep link intent
                |- Received URI: $deeplinkUri
                |- Source: $source
            """.trimIndent(),
        )
        parkedDeepLink.value = ParkedDeepLink(
            uri = deeplinkUri,
            source = source,
            scope = coroutineScope,
            isFromOnNewIntent = isFromOnNewIntent,
        )
    }

    /**
     * Some apps open one link with two intents in a row (Telegram: a plain one and a Custom Tabs one), which must
     * not route it twice.
     */
    private fun isRepeatedDelivery(deeplinkUri: Uri): Boolean {
        val isRepeated = lastReceived?.let { (uri, receivedAt) ->
            uri == deeplinkUri && receivedAt.elapsedNow() < REPEATED_DELIVERY_WINDOW
        } == true
        lastReceived = deeplinkUri to timeSource.markNow()

        return isRepeated
    }

    /** Takes [deepLink] out of the box. Returns `false` when it has already been taken or replaced. */
    fun consume(deepLink: ParkedDeepLink): Boolean = parkedDeepLink.compareAndSet(expect = deepLink, update = null)

    private companion object {
        val REPEATED_DELIVERY_WINDOW = 1.seconds
    }
}

/** A deep link waiting for the app to become routable, and where it came from. */
internal data class ParkedDeepLink(
    val uri: Uri,
    val source: DeeplinkSource,
    val scope: CoroutineScope,
    val isFromOnNewIntent: Boolean,
)