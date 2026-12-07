package com.tangem.domain.markets

/**
 * Failure of [MarketIndicatorsRepository.fetchCoinIndicators][com.tangem.domain.markets.repositories.MarketIndicatorsRepository.fetchCoinIndicators]
 * after some of its requests may already have been stored.
 *
 * @property failedSymbols symbols of the requests that failed; symbols of the succeeded requests are not listed,
 * even when the backend omitted them (no indicators for that coin is a final result)
 * @property cause         the first request failure
 */
class CoinIndicatorsFetchException(
    val failedSymbols: Set<String>,
    override val cause: Throwable,
) : RuntimeException(cause.message, cause)