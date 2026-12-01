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

/**
 * Shared in-memory cache for `GET /v1/configuration` (`builderCode` + `chainlinkApiKey`).
 *
 * The configuration is global (not per wallet); `walletId` is sent only for gateway authorization. Only successful
 * answers are cached; failures are retried on the next read. Concurrent cold reads share one network call.
 */
@Singleton
internal class PolymarketConfigurationSource @Inject constructor(
    private val polymarketApi: PolymarketApi,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private val cache = AtomicReference<PolymarketConfiguration?>(null)
    private val mutex = Mutex()

    /** Latest loaded Chainlink API key, or `null` when not loaded, disabled, or invalid. */
    val chainlinkApiKey: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    suspend fun get(walletId: String): Either<DataError, PolymarketConfiguration> {
        cache.get()?.let { return it.right() }

        return mutex.withLock {
            cache.get()?.let { return@withLock it.right() }
            fetchAndCache(walletId)
        }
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
                    cache.set(config)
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

    private companion object {
        const val MAX_KEY_LENGTH = 512
    }
}

internal data class PolymarketConfiguration(
    val builderCode: String,
    val chainlinkApiKey: String?,
) {

    override fun toString(): String =
        "PolymarketConfiguration(builderCode=$builderCode, hasChainlinkApiKey=${chainlinkApiKey != null})"
}