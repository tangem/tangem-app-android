package com.tangem.data.polymarket

import com.tangem.core.socket.SocketState
import com.tangem.data.polymarket.price.DefaultPolymarketPriceCredentialsSource
import com.tangem.data.polymarket.price.PolymarketCryptoPriceSeriesReducer
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketCredentialsStore
import com.tangem.domain.polymarket.PolymarketCryptoPriceRepository
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceFeed
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceSeries
import com.tangem.domain.polymarket.model.PolymarketCryptoPriceSeries.Status
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceAuthDto
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceCloseCode
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceFeedKey
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceMessageDto
import com.tangem.grow.datasource.polymarket.socket.PolymarketPriceSubscriptions
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

internal class DefaultPolymarketCryptoPriceRepository @Inject constructor(
    private val subscriptions: PolymarketPriceSubscriptions,
    private val credentialsSource: DefaultPolymarketPriceCredentialsSource,
    private val credentialsStore: PolymarketCredentialsStore,
    private val configurationSource: PolymarketConfigurationSource,
    private val dispatchers: CoroutineDispatcherProvider,
) : PolymarketCryptoPriceRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observePrices(
        userWalletId: UserWalletId,
        feed: PolymarketCryptoPriceFeed,
    ): Flow<PolymarketCryptoPriceSeries> {
        val key = PolymarketPriceFeedKey(
            channel = feed.channel,
            symbol = feed.symbol,
            provider = feed.provider,
            windowSeconds = feed.windowSeconds,
        )

        return credentialsStore.hasCredentials(userWalletId)
            .map { isStored -> if (isStored) readCredentials(userWalletId) else null }
            .distinctUntilChanged()
            .transformLatest { credentials ->
                if (credentials == null) {
                    emit(PolymarketCryptoPriceSeries(status = PolymarketCryptoPriceSeries.Status.UNAVAILABLE))
                    return@transformLatest
                }

                // Load configuration before opening the socket so chainlink_api_key rides in the first auth frame
                // even for Binance feeds; PolyBolt does not accept the key on an already-authenticated connection.
                configurationSource.get(userWalletId.stringValue)

                emitAll(
                    observeAuthorizedSeries(
                        userWalletId = userWalletId,
                        credentials = credentials,
                        feed = feed,
                        key = key,
                    ),
                )
            }
            .flowOn(dispatchers.default)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeAuthorizedSeries(
        userWalletId: UserWalletId,
        credentials: PolymarketPriceAuthDto.Credentials,
        feed: PolymarketCryptoPriceFeed,
        key: PolymarketPriceFeedKey,
    ): Flow<PolymarketCryptoPriceSeries> {
        if (!feed.requiresChainlinkKey()) {
            return flow {
                credentialsSource.authorize(credentials) {
                    emitAll(observeSeries(userWalletId = userWalletId, feed = feed, key = key))
                }
            }
        }

        return configurationSource.chainlinkApiKey
            .map { it != null }
            .distinctUntilChanged()
            .transformLatest { hasKey ->
                if (!hasKey) {
                    emit(PolymarketCryptoPriceSeries(status = PolymarketCryptoPriceSeries.Status.UNAVAILABLE))
                } else {
                    credentialsSource.authorize(credentials) {
                        emitAll(observeSeries(userWalletId = userWalletId, feed = feed, key = key))
                    }
                }
            }
    }

    private fun observeSeries(
        userWalletId: UserWalletId,
        feed: PolymarketCryptoPriceFeed,
        key: PolymarketPriceFeedKey,
    ): Flow<PolymarketCryptoPriceSeries> = channelFlow {
        val observer = SeriesObserver(userWalletId = userWalletId, feed = feed, key = key)
        observer.start(this)
        observer.series.collect { send(it) }
    }

    private inner class SeriesObserver(
        private val userWalletId: UserWalletId,
        private val feed: PolymarketCryptoPriceFeed,
        private val key: PolymarketPriceFeedKey,
    ) {
        val series = MutableStateFlow(PolymarketCryptoPriceSeries())
        private val socketState = MutableStateFlow<SocketState>(SocketState.Idle)
        private val hasReceivedPrice = AtomicBoolean(false)
        private val isAuthFailedPermanently = AtomicBoolean(false)
        private val hasRetriedAuth = AtomicBoolean(false)
        private val hasRequestedSnapshot = AtomicBoolean(false)
        private val hasRefreshedChainlinkKey = AtomicBoolean(false)
        private val activity = MutableSharedFlow<Unit>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

        @OptIn(ExperimentalCoroutinesApi::class)
        fun start(scope: CoroutineScope) {
            val initialTimeoutJob = scope.launch { awaitInitialTimeout() }
            val silenceJob = scope.launch { watchSilence() }
            val stateJob = scope.launch { collectState(initialTimeoutJob, silenceJob) }
            scope.launch { collectMessages(initialTimeoutJob, silenceJob, stateJob) }
        }

        private suspend fun awaitInitialTimeout() {
            delay(INITIAL_PRICE_TIMEOUT)
            if (!hasReceivedPrice.get() && !isAuthFailedPermanently.get()) {
                series.update { current ->
                    if (current.points.isEmpty() && current.status != Status.UNAVAILABLE) {
                        current.copy(status = Status.UNAVAILABLE)
                    } else {
                        current
                    }
                }
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        private suspend fun watchSilence() {
            // Starts immediately (not after the first price) so resuming a screen that already holds pre-pause
            // points still detects a silent stream within SILENCE_TIMEOUT instead of waiting 60 s.
            activity.onStart { emit(Unit) }.collectLatest {
                delay(SILENCE_TIMEOUT)
                if (isTerminal()) return@collectLatest
                if (socketState.value == SocketState.Connected) {
                    subscriptions.resubscribe(key)
                }
                series.update { current ->
                    if (current.status == Status.UNAVAILABLE) current else current.copy(status = Status.STALE)
                }

                var recoveryDelay = SILENCE_TIMEOUT
                while (!isTerminal()) {
                    delay(recoveryDelay)
                    if (isTerminal()) return@collectLatest
                    if (socketState.value == SocketState.Connected) {
                        subscriptions.reconnect()
                    }
                    recoveryDelay = (recoveryDelay * 2).coerceAtMost(MAX_RECOVERY_DELAY)
                }
            }
        }

        private fun isTerminal(): Boolean = isAuthFailedPermanently.get() || series.value.status == Status.UNAVAILABLE

        private suspend fun collectState(initialTimeoutJob: Job, silenceJob: Job) {
            subscriptions.observeState(key).collect { state ->
                socketState.value = state
                if (state is SocketState.Stopped) {
                    initialTimeoutJob.cancel()
                    silenceJob.cancel()
                    if (state.code == PolymarketPriceCloseCode.AUTHENTICATION_FAILED) {
                        subscriptions.invalidateAuth()
                    }
                }
                series.update { PolymarketCryptoPriceSeriesReducer.reduce(it, state) }
                if (state == SocketState.Connected && series.value.status == Status.STALE) {
                    activity.tryEmit(Unit)
                }
            }
        }

        private suspend fun collectMessages(initialTimeoutJob: Job, silenceJob: Job, stateJob: Job) {
            val initialKey = credentialsSource.authorization.value?.chainlinkApiKey
                ?: configurationSource.chainlinkApiKey.value
            while (true) {
                var shouldRetryAuth = false
                subscriptions.observe(key)
                    .takeWhile { message ->
                        if (message.isAuthError()) {
                            shouldRetryAuth = handleAuthError(initialTimeoutJob, silenceJob, stateJob)
                            false
                        } else {
                            true
                        }
                    }
                    .collect { message -> handleMessage(message, initialKey, initialTimeoutJob) }
                if (!shouldRetryAuth) break
            }
        }

        private fun handleAuthError(initialTimeoutJob: Job, silenceJob: Job, stateJob: Job): Boolean {
            if (hasRetriedAuth.compareAndSet(false, true)) {
                subscriptions.reconnect()
                activity.tryEmit(Unit)
                return true
            }
            stopOnAuthFailure(initialTimeoutJob, silenceJob, stateJob)
            return false
        }

        private suspend fun handleMessage(
            message: PolymarketPriceMessageDto,
            initialKey: String?,
            initialTimeoutJob: Job,
        ) {
            if (message.isChainlinkKeyRequired()) {
                if (!feed.requiresChainlinkKey()) return
                if (hasRefreshedChainlinkKey.compareAndSet(false, true) && refreshChainlinkKey(initialKey)) return
            }
            // A stream somebody else already observes sends a newcomer ticks only
            if (message.isTick() && series.value.points.isEmpty() && hasRequestedSnapshot.compareAndSet(false, true)) {
                subscriptions.resubscribe(key)
            }
            if (reduceMessage(message)) {
                hasReceivedPrice.set(true)
                hasRetriedAuth.set(false)
                initialTimeoutJob.cancel()
                activity.tryEmit(Unit)
            }
        }

        private fun stopOnAuthFailure(initialTimeoutJob: Job, silenceJob: Job, stateJob: Job) {
            isAuthFailedPermanently.set(true)
            initialTimeoutJob.cancel()
            silenceJob.cancel()
            stateJob.cancel()
            subscriptions.invalidateAuth()
            series.update { current ->
                current.copy(status = if (current.points.isNotEmpty()) Status.STALE else Status.UNAVAILABLE)
            }
        }

        private suspend fun refreshChainlinkKey(initialKey: String?): Boolean {
            val refreshedKey = configurationSource.refresh(
                walletId = userWalletId.stringValue,
                rejectedKey = initialKey,
            ).getOrNull()?.chainlinkApiKey
            // A new key updates configurationSource.chainlinkApiKey and reconnects via reconnectOn;
            // deliberately skip reducing this error frame so the series does not flicker to UNAVAILABLE.
            return refreshedKey != null && refreshedKey != initialKey
        }

        private fun reduceMessage(message: PolymarketPriceMessageDto): Boolean {
            var hasFreshPrice = false
            series.update { current ->
                val previousLast = current.points.lastOrNull()?.timestampMillis
                val next = PolymarketCryptoPriceSeriesReducer.reduce(current, message)
                val nextLast = next.points.lastOrNull()?.timestampMillis
                hasFreshPrice = next.status == Status.LIVE &&
                    nextLast != null &&
                    (previousLast == null || nextLast > previousLast)
                next
            }
            return hasFreshPrice
        }
    }

    private suspend fun readCredentials(userWalletId: UserWalletId): PolymarketPriceAuthDto.Credentials? {
        val stored = runSuspendCatching { credentialsStore.get(userWalletId) }
            .onFailure { TangemLogger.e("Failed to read the API credentials of $userWalletId", it) }
            .getOrNull()
            ?: return null

        return PolymarketPriceAuthDto.Credentials(
            apiKey = stored.apiKey,
            secret = stored.secret,
            passphrase = stored.passphrase,
        )
    }

    private fun PolymarketCryptoPriceFeed.requiresChainlinkKey(): Boolean =
        provider.equals(CHAINLINK_PROVIDER, ignoreCase = true) || channel.equals(TWAP_CHANNEL, ignoreCase = true)

    private fun PolymarketPriceMessageDto.isAuthError(): Boolean = op == PolymarketPriceMessageDto.OP_ERROR &&
        (code == PolymarketPriceMessageDto.CODE_AUTH_INVALID || code == PolymarketPriceMessageDto.CODE_AUTH_REQUIRED)

    private fun PolymarketPriceMessageDto.isChainlinkKeyRequired(): Boolean =
        op == PolymarketPriceMessageDto.OP_ERROR && code == PolymarketPriceMessageDto.CODE_CHAINLINK_KEY_REQUIRED

    private fun PolymarketPriceMessageDto.isTick(): Boolean = payload != null && payload?.points == null

    private companion object {
        const val CHAINLINK_PROVIDER = "chainlink"
        const val TWAP_CHANNEL = "price.crypto.twap"
        val SILENCE_TIMEOUT = 10.seconds
        val MAX_RECOVERY_DELAY = 30.seconds
        val INITIAL_PRICE_TIMEOUT = 60.seconds
    }
}