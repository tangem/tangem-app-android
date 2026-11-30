package com.tangem.domain.polymarket.model

import java.math.BigDecimal

/** Asks are ascending; null depth means only the top of the book is known. */
data class PolymarketBuyBook(val bestAsk: BigDecimal?, val asks: List<Level>?) {
    data class Level(val price: BigDecimal, val size: BigDecimal)
}

data class PolymarketClobMarketInfo(val tickSize: BigDecimal?, val feeRate: BigDecimal, val feeExponent: Int)