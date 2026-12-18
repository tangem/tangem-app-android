package com.tangem.features.polymarket.impl.common.feed.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.features.polymarket.impl.common.buyPrice
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.domain.polymarket.model.PolymarketTeam
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.matchPickPresentation
import com.tangem.features.polymarket.impl.common.showsLiveBadge
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeButtonTitle
import com.tangem.features.polymarket.impl.common.PolymarketTeamMatcher
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketEventRowUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketOutcomeUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketSportsUM
import com.tangem.features.polymarket.impl.navigation.isSoccerMatch
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal

internal typealias PolymarketGameOutcomeClick = (
    event: PolymarketEvent,
    game: PolymarketSportsState.Game,
    marketId: String,
    assetId: String,
    outcomePresentation: PolymarketOutcomePresentation,
) -> Unit

internal class PolymarketSportsUMConverter(
    private val isTeamAbbreviationEnabled: Boolean,
    private val onOutcomeClick: PolymarketGameOutcomeClick,
) {

    fun convert(event: PolymarketEvent, game: PolymarketSportsState.Game): PolymarketSportsUM {
        val sports = game.toSportsUM()
        return if (isAwayLeading(event, game)) sports.mirrored() else sports
    }

    fun outcomes(
        event: PolymarketEvent,
        game: PolymarketSportsState.Game?,
        quotes: Map<String, PolymarketLiveQuote> = emptyMap(),
    ): PolymarketEventRowUM? {
        if (game == null || !game.isLive && !game.isEnded) return null
        val home = restTeam(event, game.home) ?: return null
        val away = restTeam(event, game.away) ?: return null
        if (home == away) return null
        val isAwayLeading = isAwayLeading(event, game)
        val ordered = moneylineChoices(event = event, home = home, away = away)
            ?.leadingFirst(isAwayLeading)
            ?: return null
        val titles = PolymarketOutcomeButtonTitle.convert(
            listOf(home.name, away.name),
            listOf(home, away),
            isTeamAbbreviationEnabled,
        ).leadingFirst(isAwayLeading)
        return PolymarketEventRowUM(
            marketId = ordered.first().marketId,
            title = null,
            probability = null,
            outcomes = ordered.map { choice ->
                val (title, accent) = when (choice) {
                    ordered.first() -> stringReference(titles[0]) to PolymarketOutcomeAccent.Info
                    ordered.last() -> stringReference(titles[1]) to PolymarketOutcomeAccent.Error
                    else -> resourceReference(R.string.prediction_sports_draw) to PolymarketOutcomeAccent.Neutral
                }
                PolymarketOutcomeUM(
                    assetId = choice.assetId,
                    title = title,
                    price = stringReference(quotes[choice.assetId].buyPrice(choice.price).formatPolymarketPrice()),
                    accent = accent,
                    onClick = {
                        onOutcomeClick(
                            event,
                            game,
                            choice.marketId,
                            choice.assetId,
                            matchPickPresentation(title = title, accent = accent),
                        )
                    },
                )
            }.toImmutableList(),
        )
    }

    private fun isAwayLeading(event: PolymarketEvent, game: PolymarketSportsState.Game): Boolean =
        !event.isSoccerMatch && game.away?.restIndex == 0

    private fun PolymarketSportsUM.mirrored(): PolymarketSportsUM =
        copy(home = away, away = home, homeScore = awayScore, awayScore = homeScore)

    private fun <T> List<T>.leadingFirst(isAwayLeading: Boolean): List<T> = if (isAwayLeading) reversed() else this

    private fun restTeam(event: PolymarketEvent, side: PolymarketSportsState.Team?): PolymarketTeam? {
        val index = side?.restIndex ?: return null
        return event.teams?.getOrNull(index)?.takeIf { it.name == side.value.name }
    }

    private fun moneylineChoices(event: PolymarketEvent, home: PolymarketTeam, away: PolymarketTeam): List<Choice>? {
        val choices = choices(event)
        val homeChoice = choices.firstOrNull {
            PolymarketTeamMatcher.find(it.label, event.teams) == home
        } ?: return null
        val awayChoice = choices.firstOrNull {
            PolymarketTeamMatcher.find(it.label, event.teams) == away
        } ?: return null
        val draw = if (choices.size == GROUPED_MARKETS_COUNT) {
            if (homeChoice.marketId == awayChoice.marketId) return null
            choices.firstOrNull { it.marketId != homeChoice.marketId && it.marketId != awayChoice.marketId }
                ?.takeIf { it.label.startsWith("Draw (") } ?: return null
        } else {
            null
        }
        return listOfNotNull(homeChoice, draw, awayChoice)
    }

    private fun choices(event: PolymarketEvent): List<Choice> {
        if (event.totalMarketsCount > event.markets.size) return emptyList()
        val market = event.markets.singleOrNull()
        if (market != null) {
            if (market.outcomes.size != 2) return emptyList()
            return market.outcomes.map {
                Choice(marketId = market.id, assetId = it.assetId, label = it.title, price = it.probability)
            }
        }
        if (event.markets.size != GROUPED_MARKETS_COUNT) return emptyList()
        return event.markets.map { item ->
            val label = item.groupItemTitle ?: return emptyList()
            val yes = item.outcomes.firstOrNull()?.takeIf {
                item.outcomes.size == 2 && it.title.trim().equals("Yes", ignoreCase = true)
            } ?: return emptyList()
            Choice(marketId = item.id, assetId = yes.assetId, label = label, price = yes.probability)
        }
    }

    private companion object {
        const val GROUPED_MARKETS_COUNT = 3
    }

    private data class Choice(val marketId: String, val assetId: String, val label: String, val price: BigDecimal?)
}

internal fun PolymarketSportsState.Game.toSportsUM(): PolymarketSportsUM = PolymarketSportsUM(
    home = home?.value?.let { PolymarketSportsUM.Team(stringReference(it.name), it.logoUrl) },
    away = away?.value?.let { PolymarketSportsUM.Team(stringReference(it.name), it.logoUrl) },
    homeScore = score?.home?.toString(),
    awayScore = score?.away?.toString(),
    period = period?.takeIf(String::isNotBlank),
    isLiveBadgeShown = showsLiveBadge(isLive = isLive, isEnded = isEnded, period = period),
)