package com.tangem.domain.polymarket.model

data class PredictionBuyMarket(
    val market: PolymarketMarket,
    val outcome: PolymarketOutcome,
    val event: PolymarketEvent?,
)

sealed interface PredictionSellMarket {

    val market: PolymarketMarket?

    data class OfEvent(val event: PolymarketEvent, override val market: PolymarketMarket?) : PredictionSellMarket

    data class OfMatch(val match: PolymarketSoccerEvent, override val market: PolymarketMarket?) : PredictionSellMarket
}