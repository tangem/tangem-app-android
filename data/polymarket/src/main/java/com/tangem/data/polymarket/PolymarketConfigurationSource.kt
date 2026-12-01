package com.tangem.data.polymarket

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.data.common.api.safeApiCall
import com.tangem.domain.core.error.DataError
import com.tangem.grow.datasource.polymarket.PolymarketApi
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared in-memory cache for `GET /v1/configuration` (`builderCode` + `chainlinkApiKey`).
 *
 * Only successful answers are cached; failures are retried on the next read. Concurrent cold reads share one
 * network call.
 */
@Singleton
internal class PolymarketConfigurationSource @Inject constructor(
    private val polymarketApi: PolymarketApi,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private val cache = AtomicReference<PolymarketConfiguration?>(null)
    private val mutex = Mutex()

    suspend fun get(walletId: String): Either<DataError, PolymarketConfiguration> {
        cache.get()?.let { return it.right() }

        return mutex.withLock {
            cache.get()?.let { return@withLock it.right() }
            fetchAndCache(walletId)
        }
    }

    suspend fun refresh(walletId: String): Either<DataError, PolymarketConfiguration> = mutex.withLock {
        cache.set(null)
        fetchAndCache(walletId)
    }

    private suspend fun fetchAndCache(walletId: String): Either<DataError, PolymarketConfiguration> =
        withContext(dispatchers.io) {
            safeApiCall(
                call = {
                    val response = polymarketApi.getConfiguration(walletId = walletId).bind()
                    PolymarketConfiguration(
                        builderCode = response.builderCode,
                        chainlinkApiKey = response.chainlinkApiKey?.takeIf(String::isNotBlank),
                    ).also(cache::set).right()
                },
                onError = { DataError.NetworkError.NoInternetConnection().left() },
            )
        }
}

internal data class PolymarketConfiguration(
    val builderCode: String,
    val chainlinkApiKey: String?,
)