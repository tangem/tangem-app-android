package com.tangem.features.feed.model.market.details

import com.tangem.features.feed.model.market.details.formatter.getChangePercentBetween
import java.math.BigDecimal

/**
 * The price a chart marker shows: the price under the marker, else the current one. `null` while the screen has no
 * current price yet (it was opened without one and the quote has not arrived), so the zero placeholder is never shown
 */
internal fun resolveMarkerPrice(
    selectedPrice: BigDecimal?,
    currentPrice: BigDecimal,
    isCurrentPriceKnown: Boolean,
): BigDecimal? = selectedPrice ?: currentPrice.takeIf { isCurrentPriceKnown }

/**
 * The change a chart marker shows: against the price under the marker, else the current interval's change.
 * `null` for a marker while the current price is unknown, as a change against the zero placeholder is meaningless
 */
internal fun resolveMarkerPercent(
    selectedPrice: BigDecimal?,
    currentPrice: BigDecimal,
    isCurrentPriceKnown: Boolean,
    intervalPercent: BigDecimal?,
): BigDecimal? = when {
    selectedPrice == null -> intervalPercent
    isCurrentPriceKnown -> getChangePercentBetween(previousPrice = selectedPrice, currentPrice = currentPrice)
    else -> null
}