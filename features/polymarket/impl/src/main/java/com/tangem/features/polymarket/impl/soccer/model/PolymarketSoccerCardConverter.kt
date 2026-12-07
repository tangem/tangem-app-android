package com.tangem.features.polymarket.impl.soccer.model

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.common.formatPolymarketVolume
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetConverter
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM
import com.tangem.features.polymarket.impl.common.positions.PolymarketHeldOutcomes
import com.tangem.features.polymarket.impl.common.toOutcomeAccent
import com.tangem.features.polymarket.impl.soccer.ui.state.PolymarketSoccerCardUM
import com.tangem.features.polymarket.impl.common.ui.counter.PolymarketCounter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal

internal object PolymarketSoccerCardConverter {
    fun convert(
        event: PolymarketSoccerEvent,
        tab: PolymarketSoccerTab.Key,
        card: PolymarketSoccerCard,
        selectedMarketId: String? = null,
        held: PolymarketHeldOutcomes = PolymarketHeldOutcomes(),
    ): PolymarketSoccerCardUM? {
        val position = card.selectedPosition(selectedMarketId)
        val buttons = when (val content = card.content) {
            is PolymarketSoccerCard.Content.ThreeWay -> content.buttons
            is PolymarketSoccerCard.Content.TwoWay -> content.buttons
            is PolymarketSoccerCard.Content.YesNo -> content.buttons
            is PolymarketSoccerCard.Content.Rows -> content.rows
            is PolymarketSoccerCard.Content.SidePicker, is PolymarketSoccerCard.Content.OverUnderPicker ->
                position?.buttons ?: return null
        }
        val title = title(event, card) ?: return null
        val outcomes = buttons.map { button ->
            outcome(card = card, button = button, lineLabel = position?.pickerLabel, held = held) ?: return null
        }.toImmutableList()
        val rulesMarket = if (position == null) {
            card.markets.firstOrNull()
        } else {
            card.markets.find { it.id == position.marketId }
        }
        return PolymarketSoccerCardUM(
            id = card.id(tab),
            title = title,
            iconUrl = card.markets.firstOrNull()?.iconUrl?.takeIf(String::isNotBlank) ?: event.displayIconUrl,
            volume = stringReference(
                card.markets.mapNotNull { it.volume }.reduceOrNull(BigDecimal::add).formatPolymarketVolume(),
            ),
            rules = rulesMarket?.description?.takeIf(String::isNotBlank)
                ?.let { PolymarketSoccerCardUM.Rules(title, it) },
            content = content(card, position, outcomes),
            bets = bets(card, held),
        )
    }

    private fun bets(card: PolymarketSoccerCard, held: PolymarketHeldOutcomes): ImmutableList<PolymarketBetUM> {
        val lines = card.pickerPositions().orEmpty().flatMap { position ->
            position.buttons.map { button -> button to position.pickerLabel }
        }
        val buttons = when (val content = card.content) {
            is PolymarketSoccerCard.Content.ThreeWay -> content.buttons.map { it to null }
            is PolymarketSoccerCard.Content.TwoWay -> content.buttons.map { it to null }
            is PolymarketSoccerCard.Content.YesNo -> content.buttons.map { it to null }
            is PolymarketSoccerCard.Content.Rows -> content.rows.map { it to null }
            is PolymarketSoccerCard.Content.SidePicker, is PolymarketSoccerCard.Content.OverUnderPicker -> lines
        }
        return buttons.filter { (button, _) -> held.hasPrediction(button.assetId) }
            .distinctBy { (button, _) -> button.assetId }
            .mapNotNull { (button, lineLabel) ->
                val market = card.markets.find { it.id == button.marketId } ?: return@mapNotNull null
                PolymarketBetConverter.convert(
                    market = market,
                    assetId = button.assetId,
                    outcome = outcomeTitle(card, button, lineLabel),
                    accent = button.side.toOutcomeAccent(),
                    held = held,
                )
            }.toImmutableList()
    }

    /** A picker with a single line has nothing to pick: only its buttons are shown. */
    private fun content(
        card: PolymarketSoccerCard,
        position: PolymarketSoccerCard.Position?,
        outcomes: ImmutableList<PolymarketSoccerCardUM.Outcome>,
    ): PolymarketSoccerCardUM.Content {
        val pickerPositions = card.pickerPositions().orEmpty()
        return when {
            position != null && pickerPositions.size > 1 -> PolymarketSoccerCardUM.Content.Picker(
                items = pickerPositions.map { PolymarketCounter.Item(it.marketId, it.pickerLabel) }.toImmutableList(),
                selectedId = position.marketId,
                outcomes = outcomes,
            )
            card.content is PolymarketSoccerCard.Content.Rows -> PolymarketSoccerCardUM.Content.Rows(outcomes)
            else -> PolymarketSoccerCardUM.Content.Buttons(outcomes)
        }
    }

    private fun outcome(
        card: PolymarketSoccerCard,
        button: PolymarketSoccerCard.Button,
        lineLabel: String?,
        held: PolymarketHeldOutcomes,
    ): PolymarketSoccerCardUM.Outcome? {
        val market = card.markets.find { it.id == button.marketId } ?: return null
        val outcome = market.outcomes.find { it.assetId == button.assetId } ?: return null
        return PolymarketSoccerCardUM.Outcome(
            target = PolymarketSoccerCardUM.Target(market.eventId, market.id, outcome.assetId),
            title = outcomeTitle(card, button, lineLabel),
            price = stringReference(outcome.probability.formatPolymarketPrice()),
            appearance = button.side.toOutcomeAccent(),
            hasPrediction = held.hasPrediction(button.assetId),
        )
    }

    private fun outcomeTitle(
        card: PolymarketSoccerCard,
        button: PolymarketSoccerCard.Button,
        lineLabel: String?,
    ): TextReference = if (card.content is PolymarketSoccerCard.Content.Rows) {
        stringReference(button.label)
    } else {
        buttonTitle(card.key, button, lineLabel)
    }

    private fun buttonTitle(
        key: PolymarketSoccerCard.Key,
        button: PolymarketSoccerCard.Button,
        lineLabel: String?,
    ): TextReference {
        return when (button.side) {
            PolymarketSoccerCard.ButtonSide.LEFT, PolymarketSoccerCard.ButtonSide.RIGHT -> stringReference(button.label)
            PolymarketSoccerCard.ButtonSide.OVER, PolymarketSoccerCard.ButtonSide.UNDER -> if (lineLabel == null) {
                stringReference(button.label)
            } else {
                combinedReference(
                    resourceReference(
                        if (button.side == PolymarketSoccerCard.ButtonSide.OVER) {
                            R.string.prediction_match_over_short
                        } else {
                            R.string.prediction_match_under_short
                        },
                    ),
                    stringReference(" $lineLabel"),
                )
            }
            PolymarketSoccerCard.ButtonSide.MIDDLE -> resourceReference(
                if (key == PolymarketSoccerCard.Key.FIRST_TO_SCORE) {
                    R.string.prediction_sports_neither
                } else {
                    R.string.prediction_sports_draw
                },
            )
            PolymarketSoccerCard.ButtonSide.YES -> resourceReference(R.string.common_yes)
            PolymarketSoccerCard.ButtonSide.NO -> resourceReference(R.string.common_no)
        }
    }

    private fun title(event: PolymarketSoccerEvent, card: PolymarketSoccerCard): TextReference? {
        val teamSide = (card.content as? PolymarketSoccerCard.Content.OverUnderPicker)?.teamSide
        return PolymarketMatchTitles.card(
            key = card.key,
            teamName = teamSide?.let(event::team)?.let(event::displayName),
        )
    }
}