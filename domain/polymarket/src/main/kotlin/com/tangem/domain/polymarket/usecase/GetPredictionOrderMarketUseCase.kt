package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PredictionBuyMarket
import com.tangem.domain.polymarket.model.PredictionSellMarket
import com.tangem.domain.polymarket.model.findMarket
import com.tangem.domain.polymarket.model.findOutcome

class GetPredictionOrderMarketUseCase(
    private val getEvent: GetPolymarketEventUseCase,
    private val getSoccerEvent: GetPolymarketSoccerEventUseCase,
) {

    suspend fun buy(
        userWalletId: UserWalletId,
        eventId: String,
        marketId: String,
        assetId: String,
        market: PolymarketMarket?,
    ): PredictionBuyMarket? {
        val event = if (market == null) {
            getEvent(userWalletId = userWalletId, eventId = eventId).getOrNull() ?: return null
        } else {
            null
        }
        val buyMarket = market ?: event?.markets?.firstOrNull { it.id == marketId } ?: return null
        val outcome = buyMarket.findOutcome(assetId) ?: return null
        return PredictionBuyMarket(market = buyMarket, outcome = outcome, event = event)
    }

    suspend fun sell(userWalletId: UserWalletId, position: PolymarketPosition.Open): PredictionSellMarket? {
        val parentEventId = position.parentEventId
        if (parentEventId != null) {
            val match = getSoccerEvent(userWalletId = userWalletId, eventId = parentEventId).getOrNull() ?: return null
            return PredictionSellMarket.OfMatch(
                match = match,
                market = position.marketId?.let { match.findMarket(marketId = it) },
            )
        }
        val eventId = position.eventId ?: return null
        val event = getEvent(userWalletId = userWalletId, eventId = eventId).getOrNull() ?: return null
        val market = event.findMarket(position)
        val marketId = position.marketId
        if (market != null || marketId == null) {
            return PredictionSellMarket.OfEvent(event = event, market = market)
        }
        val match = getSoccerEvent(userWalletId = userWalletId, eventId = eventId).getOrNull()
        val matchMarket = match?.findMarket(marketId = marketId)
        return if (match != null && matchMarket != null) {
            PredictionSellMarket.OfMatch(match = match, market = matchMarket)
        } else {
            PredictionSellMarket.OfEvent(event = event, market = null)
        }
    }
}