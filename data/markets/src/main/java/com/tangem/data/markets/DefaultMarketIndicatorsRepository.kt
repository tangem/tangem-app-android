package com.tangem.data.markets

import arrow.core.Either
import com.tangem.data.markets.converters.CoinIndicatorsConverter
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.store.datasource.markets.TangemTechMarketsApi
import com.tangem.core.local.datastore.RuntimeStateStore
import com.tangem.data.markets.converters.MarketIndicatorsConverter
import com.tangem.domain.markets.CoinIndicators
import com.tangem.domain.markets.CoinIndicatorsFetchException
import com.tangem.domain.markets.MarketIndicators
import com.tangem.domain.markets.repositories.MarketIndicatorsRepository
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Implementation of [MarketIndicatorsRepository].
 *
 * Fetched readings are merged into a session [store] keyed by uppercase symbol (modelled on
 * `tokenExchangesStore` in [DefaultMarketsTokenRepository]), so consumers observing
 * [getCoinIndicatorsUpdates] render already-stored readings immediately while a fetch refreshes them.
 *
[REDACTED_AUTHOR]
 */
internal class DefaultMarketIndicatorsRepository(
    private val marketsApi: TangemTechMarketsApi,
    private val store: RuntimeStateStore<Map<String, CoinIndicators>>,
    private val dispatchers: CoroutineDispatcherProvider,
) : MarketIndicatorsRepository {

    override fun getCoinIndicatorsUpdates(): Flow<Map<String, CoinIndicators>> = store.get()

    override suspend fun fetchCoinIndicators(
        symbols: List<String>?,
        indicators: List<CoinIndicators.Reading.Type>?,
    ): Either<Throwable, Unit> = catchKeepingCancellation {
        withContext(dispatchers.io) {
            val indicatorsParam = indicators?.map(::toRequestValue)?.toRequestParam()
            val chunks = symbols?.takeIf { it.isNotEmpty() }
                ?.filter { it.length <= MAX_SYMBOLS_PARAM_LENGTH }
                ?.chunkedByRequestLength()
                ?: listOf(null)

            // A failed chunk must not discard the readings of the others, so every chunk is fetched
            // and merged, and the failures are reported afterwards.
            val failures = chunks.mapNotNull { chunk ->
                fetchAndStore(symbolsParam = chunk?.toRequestParam(), indicatorsParam = indicatorsParam)
                    .leftOrNull()
                    ?.let { cause -> chunk.orEmpty() to cause }
            }

            if (failures.isNotEmpty()) {
                throw CoinIndicatorsFetchException(
                    failedSymbols = failures.flatMapTo(mutableSetOf()) { (symbols, _) -> symbols },
                    cause = failures.first().second,
                )
            }
        }
    }

    private suspend fun fetchAndStore(symbolsParam: String?, indicatorsParam: String?): Either<Throwable, Unit> {
        return catchKeepingCancellation {
            val fetched = marketsApi.getCoinIndicators(symbols = symbolsParam, indicators = indicatorsParam)
                .getOrThrow()
                .assets
                .map(CoinIndicatorsConverter::convert)

            // Merge instead of replace: a single-symbol refresh must not evict other coins' readings
            store.update { stored -> stored + fetched.associateBy { it.symbol.uppercase() } }
        }
    }

    override suspend fun getMarketIndicators(
        fiatCurrencyCode: String,
        languageCode: String,
    ): Either<Throwable, MarketIndicators> = Either.catch {
        withContext(dispatchers.io) {
            MarketIndicatorsConverter.convert(marketsApi.getMarketIndicators(
                currency = fiatCurrencyCode,
                language = languageCode,
            ).getOrThrow())
        }
    }

    private inline fun <T> catchKeepingCancellation(block: () -> T): Either<Throwable, T> {
        return Either.catch { block() }.onLeft { if (it is CancellationException) throw it }
    }

    private fun List<String>.toRequestParam(): String? {
        return takeIf { it.isNotEmpty() }?.joinToString(separator = ",")
    }

    /**
     * Splits symbols so that each chunk's comma-joined `symbols` param stays within [MAX_SYMBOLS_PARAM_LENGTH].
     * Symbols longer than the limit never fit a request, so callers drop them first; an all-dropped list
     * yields no chunks, i.e. no request (not the "all coins" one).
     */
    private fun List<String>.chunkedByRequestLength(): List<List<String>> {
        val chunks = mutableListOf<MutableList<String>>()
        var currentLength = 0
        forEach { symbol ->
            val addedLength = if (currentLength == 0) symbol.length else symbol.length + 1
            val last = chunks.lastOrNull()
            if (last == null || currentLength + addedLength > MAX_SYMBOLS_PARAM_LENGTH) {
                chunks += mutableListOf(symbol)
                currentLength = symbol.length
            } else {
                last += symbol
                currentLength += addedLength
            }
        }
        return chunks
    }

    /** Wire format is the lowercase enum name (e.g. `MA_CROSS` — `ma_cross`) */
    private fun toRequestValue(type: CoinIndicators.Reading.Type): String = type.name.lowercase()

    private companion object {
        /** Max length of the comma-joined `symbols` query param accepted by `/coins/indicators`. */
        const val MAX_SYMBOLS_PARAM_LENGTH = 200
    }
}