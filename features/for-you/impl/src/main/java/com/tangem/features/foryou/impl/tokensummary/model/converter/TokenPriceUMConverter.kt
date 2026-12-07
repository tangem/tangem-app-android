package com.tangem.features.foryou.impl.tokensummary.model.converter

import com.tangem.core.ui.R
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.core.ui.format.bigdecimal.price
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.TokenQuotes
import com.tangem.features.foryou.impl.tokensummary.entity.TokenPriceUM
import com.tangem.features.foryou.model.ForYouPeriod
import org.joda.time.DateTime

/**
 * Builds the price block from the token's market data: the price and the change of the selected [ForYouPeriod]
 * (`priceChange24h` for Day, `priceChange1w` for Week, `priceChange30d` for Month, already stored as fractions).
 */
internal class TokenPriceUMConverter(
    private val appCurrency: AppCurrency,
    private val now: () -> DateTime = { DateTime.now() },
    private val formatDate: (DateTime) -> String = { date ->
        DateTimeFormatters.formatDate(date, DateTimeFormatters.dateMMMd)
    },
) {

    fun convert(quotes: TokenQuotes, period: ForYouPeriod): TokenPriceUM {
        val change = when (period) {
            ForYouPeriod.Day -> quotes.h24ChangePercent
            ForYouPeriod.Week -> quotes.weekChangePercent
            ForYouPeriod.Month -> quotes.monthChangePercent
        }

        return TokenPriceUM(
            price = quotes.currentPrice.format {
                fiat(fiatCurrencyCode = appCurrency.code, fiatCurrencySymbol = appCurrency.symbol).price()
            },
            periodCaption = resourceReference(
                id = R.string.token_summary_price_period_format,
                formatArgs = wrappedList(periodStart(period)),
            ),
            change = change?.let { changePercent ->
                TokenPriceUM.Change(
                    text = changePercent.format { percent(withoutSign = false) },
                    type = PriceChangeType.fromBigDecimal(changePercent),
                )
            },
        )
    }

    private fun periodStart(period: ForYouPeriod): String {
        val current = now()
        val start = when (period) {
            ForYouPeriod.Day -> current.minusDays(1)
            ForYouPeriod.Week -> current.minusWeeks(1)
            ForYouPeriod.Month -> current.minusDays(MONTH_DAYS)
        }
        return formatDate(start)
    }

    private companion object {
        const val MONTH_DAYS = 30
    }
}