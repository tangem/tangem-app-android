package com.tangem.features.polymarket.impl.common

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketOutcome
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.findMarket
import com.tangem.domain.polymarket.model.findOutcome
import com.tangem.features.polymarket.impl.soccer.model.PolymarketSoccerCardConverter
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
    is PolymarketSoccerCard.Content.ThreeWay -> {
        val button = cardContent.buttons.find { it.marketId == marketId && it.assetId == assetId } ?: return null
        PolymarketOutcomePresentation(
            title = PolymarketSoccerCardConverter.buttonTitle(key = key, button = button, lineLabel = null),
            accent = button.side.toOutcomeAccent(),
        )
    }
    is PolymarketSoccerCard.Content.YesNo,
    is PolymarketSoccerCard.Content.Rows,
    is PolymarketSoccerCard.Content.OverUnderPicker,
    -> null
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