package com.tangem.features.polymarket.impl.details.model.chart

import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.features.polymarket.impl.R
import com.tangem.features.polymarket.impl.common.midpoint
import com.tangem.features.polymarket.impl.common.ui.chart.PolymarketProbabilityChart.SeriesColor
import com.tangem.features.polymarket.impl.soccer.model.displayName
import com.tangem.features.polymarket.impl.soccer.model.team
import kotlinx.collections.immutable.toImmutableList

internal object PolymarketSoccerChartContent {
    private const val BINARY_OUTCOMES = 2
    private val THREE_WAY_SERIES = listOf(
        PolymarketSoccerCard.ButtonSide.LEFT,
        PolymarketSoccerCard.ButtonSide.RIGHT,
        PolymarketSoccerCard.ButtonSide.MIDDLE,
    )
    private val TWO_WAY_SERIES = listOf(PolymarketSoccerCard.ButtonSide.LEFT, PolymarketSoccerCard.ButtonSide.RIGHT)

    fun create(event: PolymarketSoccerEvent, quotes: Map<String, PolymarketLiveQuote>): PolymarketChartContent? {
        val card = event.tabs.find { it.key == PolymarketSoccerTab.Key.GAME_LINES }
            ?.cards?.find { it.key == PolymarketSoccerCard.Key.MONEYLINE } ?: return null
        val (buttons, sides) = when (val content = card.content) {
            is PolymarketSoccerCard.Content.ThreeWay -> content.buttons to THREE_WAY_SERIES
            is PolymarketSoccerCard.Content.TwoWay -> content.buttons to TWO_WAY_SERIES
            else -> return null
        }
        val ordered = sides.map { side -> buttons.singleOrNull { it.side == side } ?: return null }
        val outcomes = ordered.map { button ->
            outcome(event = event, card = card, button = button, quotes = quotes) ?: return null
        }
        val markets = card.markets.filter { market -> ordered.any { it.marketId == market.id } }
        val lifetime = PolymarketChartContent.marketLifetime(
            status = event.status,
            startDate = event.startDate,
            endDate = event.endDate,
            markets = markets,
        )
        val draw = ordered.find { it.side == PolymarketSoccerCard.ButtonSide.MIDDLE }
            ?.let { button -> outcomes[ordered.indexOf(button)] }
        return PolymarketChartContent(
            eventId = event.id,
            outcomes = outcomes.toImmutableList(),
            periods = if (lifetime.isClosed) {
                listOf(PolymarketChartPeriod.Max).toImmutableList()
            } else {
                listOf(
                    PolymarketChartPeriod.Hour,
                    PolymarketChartPeriod.SixHours,
                    PolymarketChartPeriod.Day,
                    PolymarketChartPeriod.Max,
                ).toImmutableList()
            },
            isLive = event.isLive && event.isEnded != true && !lifetime.isClosed,
            lifetime = lifetime,
            isComplementaryPair = markets.singleOrNull()?.outcomes?.size == BINARY_OUTCOMES &&
                outcomes.size == BINARY_OUTCOMES,
            candidateKeys = outcomes.map { it.key }.toSet(),
            isMoneyline = true,
            localizedTitles = draw?.let { mapOf(it.key.seriesId to resourceReference(R.string.prediction_sports_draw)) }
                .orEmpty(),
        )
    }

    private fun outcome(
        event: PolymarketSoccerEvent,
        card: PolymarketSoccerCard,
        button: PolymarketSoccerCard.Button,
        quotes: Map<String, PolymarketLiveQuote>,
    ): PolymarketChartOutcome? {
        val market = card.markets.find { it.id == button.marketId } ?: return null
        val outcome = market.outcomes.find { it.assetId == button.assetId }
            ?.takeIf { it.assetId.isNotBlank() } ?: return null
        return PolymarketChartOutcome(
            key = PolymarketChartOutcome.Key(market.id, outcome.assetId, market.version),
            title = button.title(event),
            probability = quotes[outcome.assetId].midpoint() ?: outcome.probability,
            color = when (button.side) {
                PolymarketSoccerCard.ButtonSide.LEFT -> SeriesColor.Blue
                PolymarketSoccerCard.ButtonSide.RIGHT -> SeriesColor.Red
                else -> SeriesColor.Neutral
            },
        )
    }

    private fun PolymarketSoccerCard.Button.title(event: PolymarketSoccerEvent): String = label.ifBlank {
        when (side) {
            PolymarketSoccerCard.ButtonSide.LEFT -> event.team(PolymarketSoccerCard.TeamSide.LEFT)
            PolymarketSoccerCard.ButtonSide.RIGHT -> event.team(PolymarketSoccerCard.TeamSide.RIGHT)
            else -> null
        }?.let(event::displayName).orEmpty()
    }
}