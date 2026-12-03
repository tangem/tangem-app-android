package com.tangem.data.polymarket

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.data.common.api.safeApiCall
import com.tangem.domain.core.error.DataError
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Shared in-memory cache for `GET /v1/configuration` (`builderCode` + `chainlinkApiKey`).
 *
 * The configuration is global (not per wallet); `walletId` is sent only for gateway authorization. Only successful
 * answers are cached; failures are retried on the next read. A disabled (`null`) Chainlink key expires after
 * [NULL_KEY_CACHE_TTL] so re-enabling it on the backend takes effect without an app restart. Concurrent cold reads
 * share one network call.
 */
@Singleton
internal class PolymarketConfigurationSource internal constructor(
    private val polymarketApi: PolymarketApi,
    private val dispatchers: CoroutineDispatcherProvider,
    private val timeSource: TimeSource,
) {

    private val cache = AtomicReference<CachedEntry?>(null)
    private val mutex = Mutex()

    /** Latest loaded Chainlink API key, or `null` when not loaded, disabled, or invalid. */
    val chainlinkApiKey: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    @Inject
    constructor(
        polymarketApi: PolymarketApi,
        dispatchers: CoroutineDispatcherProvider,
    ) : this(
        polymarketApi = polymarketApi,
        dispatchers = dispatchers,
        timeSource = TimeSource.Monotonic,
    )

    suspend fun get(walletId: String): Either<DataError, PolymarketConfiguration> {
        cache.get()?.takeIf(CachedEntry::isFresh)?.let { return it.config.right() }

        return mutex.withLock {
            val current = cache.get()
            if (current != null && current.isFresh()) return@withLock current.config.right()
            fetchAndCache(walletId).fold(
                ifLeft = { error -> current?.config?.right() ?: error.left() },
                ifRight = { it.right() },
            )
        }
    }

    /**
     * Re-fetches configuration if the cached Chainlink key still matches [rejectedKey], so concurrent
     * `chainlink_key_required` errors share one network call. Preserves the cached value if the network call fails.
     */
    suspend fun refresh(walletId: String, rejectedKey: String?): Either<DataError, PolymarketConfiguration> =
        mutex.withLock {
            val current = cache.get()
            if (current != null && current.config.chainlinkApiKey != rejectedKey) {
                return@withLock current.config.right()
            }
            fetchAndCache(walletId)
        }

    private suspend fun fetchAndCache(walletId: String): Either<DataError, PolymarketConfiguration> =
        withContext(dispatchers.io) {
            safeApiCall(
                call = {
                    val response = polymarketApi.getConfiguration(walletId = walletId).bind()
                    val config = PolymarketConfiguration(
                        builderCode = response.builderCode,
                        chainlinkApiKey = response.chainlinkApiKey?.normalizeChainlinkApiKey(),
                    )
                    val expiresAt = if (config.chainlinkApiKey == null) {
                        timeSource.markNow() + NULL_KEY_CACHE_TTL
                    } else {
                        null
                    }
                    cache.set(CachedEntry(config = config, expiresAt = expiresAt))
                    chainlinkApiKey.value = config.chainlinkApiKey
                    config.right()
                },
                onError = { DataError.NetworkError.NoInternetConnection().left() },
            )
        }

    // PolyBolt rejects malformed keys (outside 1..512 printable ASCII) with `auth_invalid`, blocking the whole socket.
    private fun String.normalizeChainlinkApiKey(): String? {
        val trimmed = trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length > MAX_KEY_LENGTH || !trimmed.all { ch -> ch in ' '..'~' }) {
            TangemLogger.e("Polymarket Chainlink API key rejected: invalid format (length=${trimmed.length})")
            return null
        }

        return trimmed
    }

    private data class CachedEntry(
        val config: PolymarketConfiguration,
        val expiresAt: TimeMark?,
    ) {
        fun isFresh(): Boolean = expiresAt == null || !expiresAt.hasPassedNow()
    }

    companion object {
        private const val MAX_KEY_LENGTH = 512
        internal val NULL_KEY_CACHE_TTL = 5.minutes
    }
}

internal data class PolymarketConfiguration(
    val builderCode: String,
    val chainlinkApiKey: String?,
) {

    override fun toString(): String =
        "PolymarketConfiguration(builderCode=$builderCode, hasChainlinkApiKey=${chainlinkApiKey != null})"
}