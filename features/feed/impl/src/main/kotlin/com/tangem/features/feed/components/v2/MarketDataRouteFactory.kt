package com.tangem.features.feed.components.v2

import arrow.core.getOrElse
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.feed.nav.FeedRoute
import javax.inject.Inject

/**
 * Builds the Market data page route for a token of the outlook. The route carries no quotes: the page loads the price
 * and the changes itself and shows them as soon as they arrive.
 */
internal class MarketDataRouteFactory @Inject constructor(
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
) {

    suspend fun create(currency: CryptoCurrency): FeedRoute.MarketsTokenDetails? {
        val rawId = currency.id.rawCurrencyId ?: return null
        return create(rawId = rawId, name = currency.name, symbol = currency.symbol, imageUrl = currency.iconUrl)
    }

    private suspend fun create(
        rawId: CryptoCurrency.RawID,
        name: String,
        symbol: String,
        imageUrl: String?,
    ): FeedRoute.MarketsTokenDetails {
        val appCurrency = getSelectedAppCurrencyUseCase.invokeSync().getOrElse { AppCurrency.Default }

        return FeedRoute.MarketsTokenDetails(
            token = TokenMarketParams(
                id = rawId,
                name = name,
                symbol = symbol,
                tokenQuotes = TokenMarketParams.Quotes(
                    currentPrice = null,
                    h24Percent = null,
                    weekPercent = null,
                    monthPercent = null,
                ),
                imageUrl = imageUrl,
            ),
            appCurrency = appCurrency,
            shouldShowPortfolio = true,
            analyticsParams = FeedRoute.MarketsTokenDetails.AnalyticsParams(
                blockchain = null,
                source = AnalyticsParam.ScreensSources.ForYou.value,
            ),
        )
    }
}