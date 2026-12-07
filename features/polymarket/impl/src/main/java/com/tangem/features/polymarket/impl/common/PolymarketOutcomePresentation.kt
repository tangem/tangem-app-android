package com.tangem.features.polymarket.impl.common

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketOutcome
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.findMarket
import com.tangem.domain.polymarket.model.findOutcome
import java.math.BigDecimal

/**
 * Display overrides for an outcome chip when the match card defines the team side color or signed spread line
 * (e.g. a soccer Spreads market where Polymarket's `outcomeIndex` follows the favorite rather than the card side).
 */
internal data class PolymarketOutcomePresentation(
    val title: TextReference? = null,
    val accent: PolymarketOutcomeAccent? = null,
)

internal fun PolymarketSoccerCard.ButtonSide.toOutcomeAccent(): PolymarketOutcomeAccent = when (this) {
    PolymarketSoccerCard.ButtonSide.LEFT,
    PolymarketSoccerCard.ButtonSide.YES,
    PolymarketSoccerCard.ButtonSide.OVER,
    -> PolymarketOutcomeAccent.Info
    PolymarketSoccerCard.ButtonSide.RIGHT,
    PolymarketSoccerCard.ButtonSide.NO,
    PolymarketSoccerCard.ButtonSide.UNDER,
    -> PolymarketOutcomeAccent.Error
    PolymarketSoccerCard.ButtonSide.MIDDLE -> PolymarketOutcomeAccent.Neutral
}

internal fun PolymarketSoccerCard.Button.title(key: PolymarketSoccerCard.Key, lineLabel: String?): TextReference =
    when (side) {
        PolymarketSoccerCard.ButtonSide.LEFT, PolymarketSoccerCard.ButtonSide.RIGHT -> stringReference(label)
        PolymarketSoccerCard.ButtonSide.OVER, PolymarketSoccerCard.ButtonSide.UNDER -> if (lineLabel == null) {
            stringReference(label)
        } else {
            combinedReference(
                resourceReference(
                    if (side == PolymarketSoccerCard.ButtonSide.OVER) {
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

internal fun matchPickPresentation(title: TextReference, accent: PolymarketOutcomeAccent) =
    PolymarketOutcomePresentation(
        title = title.takeUnless { it is TextReference.Str && it.value.isBlank() },
        accent = accent,
    )

internal fun PolymarketSoccerEvent.resolveMatchPick(marketId: String, assetId: String): PolymarketOutcomePresentation? {
    for (tab in tabs) {
        for (card in tab.cards) {
            card.matchPick(marketId = marketId, assetId = assetId)?.let { return it }
        }
    }
    return null
}

internal fun PolymarketSoccerEvent.resolveOutcomePresentation(
    marketId: String,
    assetId: String,
    fallbackTitle: String? = null,
    useShortLabel: Boolean = true,
): PolymarketOutcomePresentation? {
    for (tab in tabs) {
        for (card in tab.cards) {
            card.resolveOutcomePresentation(
                marketId = marketId,
                assetId = assetId,
                fallbackTitle = fallbackTitle,
                useShortLabel = useShortLabel,
            )?.let { return it }
        }
    }
    return null
}

internal fun PolymarketSoccerEvent.resolvePositionOutcomePresentation(
    position: PolymarketPosition.Open,
    useShortLabel: Boolean = false,
): PolymarketOutcomePresentation? {
    val marketId = position.marketId ?: return null
    val market = tabs.asSequence()
        .flatMap { it.cards }
        .flatMap { it.markets }
        .firstOrNull { it.id == marketId }
    val resolvedAssetId = market?.findOutcome(position)?.assetId ?: position.id.assetId
    return resolveOutcomePresentation(
        marketId = marketId,
        assetId = resolvedAssetId,
        fallbackTitle = position.outcome,
        useShortLabel = useShortLabel,
    )
}

internal fun PolymarketEvent.resolvePositionOutcomePresentation(
    position: PolymarketPosition.Open,
): PolymarketOutcomePresentation? {
    val market = findMarket(position) ?: return null
    val outcome = market.findOutcome(position) ?: return null
    return market.spreadOutcomePresentation(outcome)
}

internal fun PolymarketMarket.spreadOutcomePresentation(outcome: PolymarketOutcome): PolymarketOutcomePresentation? {
    if (!isSpreadMarket) return null
    val marketLine = line ?: return null
    val signedLine = when (outcomes.indexOf(outcome)) {
        0 -> marketLine
        1 -> marketLine.negate()
        else -> return null
    }
    return PolymarketOutcomePresentation(title = stringReference(outcome.title.withSpreadLine(signedLine)))
}

internal fun String.withSpreadLine(line: BigDecimal): String {
    val formatted = formatSignedSpreadLine(line)
    return when {
        isBlank() -> formatted
        endsWith(formatted) -> this
        else -> "$this $formatted"
    }
}

private fun PolymarketSoccerCard.resolveOutcomePresentation(
    marketId: String,
    assetId: String,
    fallbackTitle: String?,
    useShortLabel: Boolean,
): PolymarketOutcomePresentation? = when (val cardContent = content) {
    is PolymarketSoccerCard.Content.SidePicker -> sidePickerPresentation(
        content = cardContent,
        marketId = marketId,
        assetId = assetId,
        fallbackTitle = fallbackTitle,
        useShortLabel = useShortLabel,
    )
    is PolymarketSoccerCard.Content.TwoWay -> {
        val button = cardContent.buttons.find { it.marketId == marketId && it.assetId == assetId } ?: return null
        PolymarketOutcomePresentation(accent = button.side.toOutcomeAccent())
    }
    is PolymarketSoccerCard.Content.ThreeWay,
    is PolymarketSoccerCard.Content.YesNo,
    is PolymarketSoccerCard.Content.Rows,
    is PolymarketSoccerCard.Content.OverUnderPicker,
    -> null
}

private fun PolymarketSoccerCard.matchPick(marketId: String, assetId: String): PolymarketOutcomePresentation? {
    val buttons = when (val cardContent = content) {
        is PolymarketSoccerCard.Content.SidePicker -> return resolveOutcomePresentation(
            marketId = marketId,
            assetId = assetId,
            fallbackTitle = null,
            useShortLabel = true,
        )
        is PolymarketSoccerCard.Content.OverUnderPicker -> cardContent.positions.flatMap { position ->
            position.buttons.map { it to position.pickerLabel }
        }
        is PolymarketSoccerCard.Content.ThreeWay -> cardContent.buttons.map { it to null }
        is PolymarketSoccerCard.Content.TwoWay -> cardContent.buttons.map { it to null }
        is PolymarketSoccerCard.Content.YesNo -> cardContent.buttons.map { it to null }
        is PolymarketSoccerCard.Content.Rows -> cardContent.rows.map { it to null }
    }
    val (button, lineLabel) = buttons.find { (button, _) ->
        button.marketId == marketId && button.assetId == assetId
    } ?: return null
    return matchPickPresentation(
        title = button.title(key = key, lineLabel = lineLabel),
        accent = button.side.toOutcomeAccent(),
    )
}

private fun PolymarketSoccerCard.sidePickerPresentation(
    content: PolymarketSoccerCard.Content.SidePicker,
    marketId: String,
    assetId: String,
    fallbackTitle: String?,
    useShortLabel: Boolean,
): PolymarketOutcomePresentation? {
    val position = content.positions.find { it.marketId == marketId } ?: return null
    val button = position.buttons.find { it.assetId == assetId } ?: return null
    val signedLine = if (button.side == PolymarketSoccerCard.ButtonSide.LEFT) {
        position.line
    } else {
        position.line.negate()
    }
    val outcomeTitle = markets.find { it.id == marketId }
        ?.outcomes
        ?.find { it.assetId == assetId }
        ?.title
        ?: fallbackTitle
    val shortLabel = button.label.takeIf { useShortLabel && it.isNotBlank() }
    return PolymarketOutcomePresentation(
        title = (shortLabel ?: outcomeTitle?.withSpreadLine(signedLine))?.let(::stringReference),
        accent = button.side.toOutcomeAccent(),
    )
}

private val PolymarketMarket.isSpreadMarket: Boolean
    get() = sportsMarketType == SPREADS_MARKET_TYPE || sportsMarketType?.endsWith(SPREADS_SUFFIX) == true

private fun formatSignedSpreadLine(line: BigDecimal): String = when {
    line.signum() > 0 -> "+${line.stripTrailingZeros().toPlainString()}"
    line.signum() < 0 -> line.stripTrailingZeros().toPlainString()
    else -> "0"
}

private const val SPREADS_MARKET_TYPE = "spreads"
private const val SPREADS_SUFFIX = "_spreads"