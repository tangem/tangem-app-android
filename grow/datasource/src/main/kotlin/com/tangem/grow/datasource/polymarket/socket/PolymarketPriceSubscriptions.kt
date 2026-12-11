package com.tangem.grow.datasource.polymarket.socket

import com.tangem.core.socket.ClosePolicy
import com.tangem.core.socket.KeyedSubscriptions
import com.tangem.core.socket.SocketChannelFactory
import com.tangem.core.socket.SocketClose
import com.tangem.core.socket.SocketLifecycle
import com.tangem.core.socket.SocketSpec
import com.tangem.core.socket.SocketState
import com.tangem.grow.datasource.BuildConfig
import com.tangem.grow.datasource.config.PolymarketClob
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceCloseCode.AUTHENTICATION_FAILED
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceCloseCode.POLICY_VIOLATION
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceCloseCode.SERVER_DRAINING
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceMessageDto.Companion.OP_ERROR
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceSubscriptionsDto.Operation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

class PolymarketPriceSubscriptions internal constructor(
    private val subscriptions: KeyedSubscriptions<PolymarketPriceFeedKey, PolymarketPriceSocket>,
    private val onReconnect: () -> Unit = {},
    private val onInvalidateAuth: () -> Unit = {},
    private val onObserveStart: () -> Unit = {},
    private val isAcceptingMessages: () -> Boolean = { true },
) {

    /**
     * Price frames of the [key]'s stream, and the errors the server answers on its channel or on the connection, so
     * that the consumer can tell a refused subscription from a quiet one. An error names its channel only: with two
     * feeds of one channel observed at once, each sees the other's error.
     */
    fun observe(key: PolymarketPriceFeedKey): Flow<PolymarketPriceMessageDto> {
        val keys = setOf(key)

        return subscriptions.observe(keys, PolymarketPriceSocket::messages) { keys }
            .onStart { onObserveStart() }
            .filter { message ->
                if (!isAcceptingMessages()) return@filter false
                if (message.op == OP_ERROR) {
                    message.channel == null || message.channel == key.channel
                } else {
                    message.belongsTo(key)
                }
            }
    }

    /** Connection state behind the [key]'s stream. Observing it does not open the socket: only [observe] does. */
    fun observeState(key: PolymarketPriceFeedKey): Flow<SocketState> {
        val keys = setOf(key)

        return subscriptions.observe(keys, PolymarketPriceSocket::state) { keys }.distinctUntilChanged()
    }

    /** Asks for the snapshot of an observed [key] again: the server sends one only in answer to a subscription. */
    fun resubscribe(key: PolymarketPriceFeedKey) = subscriptions.resubscribe(setOf(key))

    /** Closes the current connection and opens a fresh one with re-authentication, dropping trailing frames. */
    fun reconnect() = onReconnect()

    /** Closes the current connection without retrying until a new observation starts or authorization changes. */
    fun invalidateAuth() = onInvalidateAuth()

    private data class Session(
        val authorization: PolymarketPriceAuthDto.Authorization?,
        val generation: Long,
        val isAuthSuspended: Boolean,
    )

    internal companion object {

        /** The server serves at most this many subscriptions over one connection. */
        private const val MAX_SUBSCRIPTIONS_PER_CONNECTION = 64

        /**
         * @param authorization CLOB API credentials of the wallet in use plus the optional Chainlink API key.
         * The socket stays closed while there is nothing and reconnects whenever either changes.
         */
        fun create(
            factory: SocketChannelFactory,
            scope: CoroutineScope,
            authorization: StateFlow<PolymarketPriceAuthDto.Authorization?>,
        ): PolymarketPriceSubscriptions {
            val reconnectGeneration = MutableStateFlow(0L)
            val openedGeneration = AtomicLong(0L)
            val isAuthSuspended = MutableStateFlow(false)
            // Initial null keeps credentials out of memory when idle and avoids an extra open on cold start.
            val session = combine(
                authorization.onEach { isAuthSuspended.value = false },
                reconnectGeneration,
                isAuthSuspended,
            ) { auth, generation, suspended ->
                Session(
                    authorization = auth,
                    generation = generation,
                    isAuthSuspended = suspended,
                )
            }.stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(replayExpirationMillis = 0),
                initialValue = Session(authorization = null, generation = 0L, isAuthSuspended = false),
            )

            return PolymarketPriceSubscriptions(
                subscriptions = KeyedSubscriptions(
                    scope = scope,
                    newService = { _, openKeys ->
                        createService(
                            factory = factory,
                            authorization = authorization,
                            session = session,
                            reconnectGeneration = reconnectGeneration,
                            openedGeneration = openedGeneration,
                            openKeys = openKeys,
                        )
                    },
                    subscribe = { keys -> updateSubscriptions(frame(Operation.SUBSCRIBE, keys)) },
                    unsubscribe = { keys -> updateSubscriptions(frame(Operation.UNSUBSCRIBE, keys)) },
                    maxKeysPerService = MAX_SUBSCRIPTIONS_PER_CONNECTION,
                ),
                onReconnect = {
                    if (openedGeneration.get() >= reconnectGeneration.value) {
                        reconnectGeneration.update { it + 1 }
                    }
                },
                onInvalidateAuth = { isAuthSuspended.value = true },
                onObserveStart = { isAuthSuspended.value = false },
                isAcceptingMessages = {
                    BuildConfig.MOCK_DATA_SOURCE || openedGeneration.get() >= reconnectGeneration.value
                },
            )
        }

        @Suppress("LongParameterList")
        private fun createService(
            factory: SocketChannelFactory,
            authorization: StateFlow<PolymarketPriceAuthDto.Authorization?>,
            session: StateFlow<Session>,
            reconnectGeneration: StateFlow<Long>,
            openedGeneration: AtomicLong,
            openKeys: () -> Set<PolymarketPriceFeedKey>,
        ): PolymarketPriceSocket {
            if (BuildConfig.MOCK_DATA_SOURCE) return FakePolymarketPriceSocket()

            return factory.createPolymarketPriceSocket(
                SocketSpec(
                    url = PolymarketClob.LIVE_DATA_SOCKET_URL,
                    lifecycle = SocketLifecycle { session.map { it.authorization != null && !it.isAuthSuspended } },
                    reconnectOn = session,
                    closePolicy = PolymarketPriceClosePolicy(),
                    onOpen = {
                        openedGeneration.set(reconnectGeneration.value)
                        val current = checkNotNull(authorization.value) {
                            "No CLOB credentials to authorize the live-data socket with"
                        }
                        send(
                            PolymarketPriceAuthDto.serializer(),
                            PolymarketPriceAuthDto(
                                credentials = current.credentials,
                                chainlinkApiKey = current.chainlinkApiKey,
                            ),
                        )
                        val keys = openKeys()
                        if (keys.isNotEmpty()) {
                            send(PolymarketPriceSubscriptionsDto.serializer(), frame(Operation.SUBSCRIBE, keys))
                        }
                    },
                ),
            )
        }

        private fun frame(operation: Operation, keys: Set<PolymarketPriceFeedKey>) = PolymarketPriceSubscriptionsDto(
            operation = operation,
            subscriptions = keys
                .sortedWith(compareBy(PolymarketPriceFeedKey::channel, PolymarketPriceFeedKey::symbol))
                .map { key ->
                    PolymarketPriceSubscriptionsDto.Subscription(
                        channel = key.channel,
                        filter = PolymarketPriceSubscriptionsDto.Filter(
                            symbol = key.symbol,
                            provider = key.provider,
                            windowSeconds = key.windowSeconds,
                        ),
                    )
                },
        )
    }
}

/**
 * A stream is told apart by its channel and symbol; the averaging window and the provider count only when both the
 * key and the frame name them. The server may spell a symbol either `btcusd` or `BTC/USD`.
 */
private fun PolymarketPriceMessageDto.belongsTo(key: PolymarketPriceFeedKey): Boolean {
    val payload = payload ?: return false

    return channel == key.channel &&
        payload.symbol?.normalizedSymbol() == key.symbol.normalizedSymbol() &&
        (key.windowSeconds == null || payload.windowSeconds == null || payload.windowSeconds == key.windowSeconds) &&
        (key.provider == null || payload.source == null || payload.source.equals(key.provider, ignoreCase = true))
}

private fun String.normalizedSymbol(): String = filter(Char::isLetterOrDigit).lowercase()

/**
 * Rejected credentials and a policy violation are not retried; a server that announces a restart asks for one
 * reconnect at a random moment within ten seconds.
 */
internal class PolymarketPriceClosePolicy(private val random: Random = Random.Default) : ClosePolicy {

    override fun decide(close: SocketClose): ClosePolicy.Decision = when (close.code) {
        AUTHENTICATION_FAILED, POLICY_VIOLATION -> ClosePolicy.Decision.Stop
        SERVER_DRAINING -> ClosePolicy.Decision.RetryAfter(random.nextLong(MAX_DRAINING_DELAY_MILLIS + 1).milliseconds)
        else -> ClosePolicy.Decision.Retry
    }

    private companion object {
        const val MAX_DRAINING_DELAY_MILLIS = 10_000L
    }
}