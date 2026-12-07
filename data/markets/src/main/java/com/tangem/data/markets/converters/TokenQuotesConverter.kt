package com.tangem.data.markets.converters

import com.tangem.datasource.api.tangemTech.models.QuotesResponse
import com.tangem.domain.markets.TokenQuotes
import com.tangem.domain.models.currency.CryptoCurrency

/**
 * Unlike [TokenQuotesShortConverter], a price change the api did not send stays `null` instead of turning into zero,
 * so a consumer can tell "no data" from a real 0% and keep the last known value via `populateWith`
 */
internal object TokenQuotesConverter {

    fun convert(tokenId: CryptoCurrency.RawID, value: QuotesResponse): TokenQuotes {
        val quote = requireNotNull(value.quotes[tokenId.value]) {
            "$tokenId is not found in the response. This shouldn't have happened."
        }
        return TokenQuotes(
            currentPrice = requireNotNull(quote.price) {
                "Price is not found in the QuotesResponse. This shouldn't have happened."
            },
            h24ChangePercent = quote.priceChange24h?.movePointLeft(2),
            weekChangePercent = quote.priceChange1w?.movePointLeft(2),
            monthChangePercent = quote.priceChange30d?.movePointLeft(2),
            m3ChangePercent = null,
            m6ChangePercent = null,
            yearChangePercent = null,
            allTimeChangePercent = null,
        )
    }
}