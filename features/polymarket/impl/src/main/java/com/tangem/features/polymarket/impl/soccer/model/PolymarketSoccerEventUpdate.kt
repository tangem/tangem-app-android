package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent

internal fun PolymarketSoccerEvent.withMainEvent(update: PolymarketEvent): PolymarketSoccerEvent {
    val markets = update.markets.associateBy { it.id }
    return copy(
        status = update.status,
        isLive = update.isLive,
        // Only matched Moneyline prices may receive a new timestamp in the chart.
        dataFetchedAt = if (hasCurrentMoneyline(update)) update.dataFetchedAt else dataFetchedAt,
        tabs = tabs.map { tab ->
            tab.copy(cards = tab.cards.map { card ->
                card.copy(markets = card.markets.map { market ->
                    markets[market.id]?.takeIf(market::canUpdateFrom) ?: market
                })
            })
        },
    )
}

private fun PolymarketMarket.canUpdateFrom(next: PolymarketMarket?): Boolean =
    next != null && next.eventId == eventId && next.version == version &&
        next.outcomes.map { it.assetId }.toSet() == outcomes.map { it.assetId }.toSet()

/** A market of a child event: the BFF serves those inside the match only, never by their own event id. */
internal fun PolymarketSoccerEvent.findChildMarket(marketId: String): PolymarketMarket? =
    tabs.asSequence().flatMap { it.cards }.flatMap { it.markets }
        .firstOrNull { it.id == marketId && it.eventId != id }

internal val PolymarketSoccerEvent.displayIconUrl: String?
    get() = iconUrl?.takeIf(String::isNotBlank)
        ?: imageUrl?.takeIf(String::isNotBlank)
        ?: league.imageUrl?.takeIf(String::isNotBlank)

internal fun PolymarketMarket.withMatchIcon(match: PolymarketSoccerEvent): PolymarketMarket = copy(
    iconUrl = iconUrl?.takeIf(String::isNotBlank) ?: match.displayIconUrl,
    imageUrl = imageUrl?.takeIf(String::isNotBlank),
)

internal fun PolymarketSoccerEvent.hasCurrentMoneyline(update: PolymarketEvent): Boolean {
    val moneyline = tabs.find { it.key == PolymarketSoccerTab.Key.GAME_LINES }
        ?.cards?.find { it.key == PolymarketSoccerCard.Key.MONEYLINE } ?: return false
    return moneyline.markets.all { market -> market.canUpdateFrom(update.markets.find { it.id == market.id }) }
}