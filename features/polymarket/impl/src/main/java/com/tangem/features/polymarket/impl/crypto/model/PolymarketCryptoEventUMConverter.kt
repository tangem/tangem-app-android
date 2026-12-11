package com.tangem.features.polymarket.impl.crypto.model

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketCryptoPricePoint
import com.tangem.domain.polymarket.model.PolymarketCryptoWindow
import com.tangem.domain.polymarket.model.PolymarketCryptoWindowPhase
import com.tangem.domain.polymarket.model.PolymarketCryptoWinner
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.features.polymarket.impl.common.PolymarketEventFormatting.formatEasternDate
import com.tangem.features.polymarket.impl.common.buyPrice
import com.tangem.features.polymarket.impl.common.formatPolymarketCountdown
import com.tangem.features.polymarket.impl.common.polymarketTimeLeft
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.common.polymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.toResolutionSourceUM
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart
import com.tangem.features.polymarket.impl.crypto.ui.CRYPTO_CHART_RENDER_DELAY_MILLIS
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoBodyUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoEventUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoFooterUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoOutcomeUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoPriceUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoResultUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Turns the state of the crypto Up/Down screen into what the screen draws.
 *
 * It keeps what has to outlive a single state: the size of the last known price, which sets the precision of a
 * window that has no price of its own yet, and the chart points and tabs, which the screen expects to be the
 * same instances for as long as nothing in them has changed.
 */
internal class PolymarketCryptoEventUMConverter(
    private val categoryLabel: String?,
    private val clockFormat: PolymarketCryptoClockFormat,
    private val onTabClick: (String) -> Unit,
) {

    private var priceReference: BigDecimal? = null
    private var chartSource: List<PolymarketCryptoPricePoint>? = null
    private var chartPoints: ImmutableList<PolymarketCryptoChart.Point> = persistentListOf()
    private var tabKeys: List<TabKey> = emptyList()
    private var tabs: ImmutableList<TangemTabItemUM> = persistentListOf()

    /** @param quickBetAssetId outcome whose menu is open */
    fun convert(
        state: PolymarketCryptoEventState.Content,
        isDescriptionExpanded: Boolean,
        quickBetAssetId: String? = null,
        isBalanceHidden: Boolean = false,
    ): PolymarketCryptoEventUM.Content {
        val event = state.windows.shown
        val window = state.windows.window
        val phase = state.phase
        val digits = fractionDigits(window, state.points)
        val shownPrice = state.points.priceShownAt(state.nowMillis)
        val result = if (phase == PolymarketCryptoWindowPhase.ENDED) convertResult(event, state.winner) else null
        val resultInBody = result?.takeIf { state.points.isEmpty() }
        return PolymarketCryptoEventUM.Content(
            title = stringReference(event.title),
            iconUrl = event.iconUrl,
            categoryLabel = categoryLabel?.let(::stringReference),
            isLive = phase == PolymarketCryptoWindowPhase.LIVE && !state.isPriceStale,
            isEnded = phase == PolymarketCryptoWindowPhase.ENDED,
            countdown = convertCountdown(window, phase, state.nowMillis),
            priceToBeat = convertPriceToBeat(state, digits),
            currentPrice = convertCurrentPrice(state, shownPrice, digits),
            priceMove = convertPriceMove(
                priceToBeat = window.priceToBeat,
                movedTo = when (phase) {
                    PolymarketCryptoWindowPhase.UPCOMING -> null
                    PolymarketCryptoWindowPhase.LIVE -> shownPrice
                    PolymarketCryptoWindowPhase.ENDED -> window.finalPrice.takeIf { state.winner != null }
                },
                digits = digits,
            ),
            isPriceMoveBelowTitle = digits > INLINE_MOVE_MAX_FRACTION_DIGITS,
            body = when {
                resultInBody != null -> PolymarketCryptoBodyUM.Result(resultInBody)
                state.isPriceUnavailable && state.points.isEmpty() -> PolymarketCryptoBodyUM.None
                else -> convertChart(state, digits)
            },
            tabs = convertTabs(state),
            footer = PolymarketCryptoFooterUM(
                result = result?.title.takeIf { resultInBody == null },
                liveLink = convertLiveLink(state),
                outcomes = convertOutcomes(state, quickBetAssetId, isBalanceHidden),
            ),
            description = event.description.takeIf(String::isNotBlank)?.let(::stringReference),
            isDescriptionExpanded = isDescriptionExpanded,
            resolutionDate = stringReference(formatEasternDate(raw = event.endDate)),
            marketOpenedDate = stringReference(formatEasternDate(raw = event.startDate)),
            resolutionSource = event.resolutionSource.toResolutionSourceUM(),
        )
    }

    private fun convertPriceToBeat(state: PolymarketCryptoEventState.Content, digits: Int): PolymarketCryptoPriceUM {
        val window = state.windows.window
        if (state.phase != PolymarketCryptoWindowPhase.UPCOMING) {
            return PolymarketCryptoPriceUM.Value(formatPrice(window.priceToBeat, digits))
        }
        val start = clockFormat.clock(atMillis = window.start.toEpochMilli(), nowMillis = state.nowMillis)
        return PolymarketCryptoPriceUM.Note(resourceReference(R.string.prediction_crypto_starts_at, wrappedList(start)))
    }

    private fun convertCurrentPrice(
        state: PolymarketCryptoEventState.Content,
        shownPrice: BigDecimal?,
        digits: Int,
    ): PolymarketCryptoPriceUM = when {
        state.phase == PolymarketCryptoWindowPhase.ENDED -> PolymarketCryptoPriceUM.Value(
            formatPrice(state.windows.window.finalPrice, digits),
        )
        shownPrice != null || state.isPriceUnavailable -> PolymarketCryptoPriceUM.Value(
            formatPrice(shownPrice, digits),
        )
        else -> PolymarketCryptoPriceUM.Loading
    }

    private fun convertLiveLink(state: PolymarketCryptoEventState.Content): PolymarketCryptoFooterUM.LiveLink = when {
        state.windows.liveTargetAt(state.nowMillis) == null -> PolymarketCryptoFooterUM.LiveLink.Hidden
        state.windows.isGoingToLive -> PolymarketCryptoFooterUM.LiveLink.Loading
        else -> PolymarketCryptoFooterUM.LiveLink.Shown
    }

    private fun fractionDigits(window: PolymarketCryptoWindow, points: List<PolymarketCryptoPricePoint>): Int {
        val reference = window.priceToBeat ?: window.finalPrice ?: points.firstOrNull()?.price
        if (reference != null) priceReference = reference
        return PolymarketCryptoPriceFormat.fractionDigits(reference ?: priceReference)
    }

    private fun formatPrice(price: BigDecimal?, digits: Int): TextReference =
        stringReference(PolymarketCryptoPriceFormat.format(price, digits))

    private fun convertCountdown(
        window: PolymarketCryptoWindow,
        phase: PolymarketCryptoWindowPhase,
        nowMillis: Long,
    ): TextReference? = when (phase) {
        PolymarketCryptoWindowPhase.UPCOMING -> resourceReference(
            R.string.prediction_crypto_starts_in,
            wrappedList(formatPolymarketCountdown((window.start.toEpochMilli() - nowMillis).milliseconds)),
        )
        PolymarketCryptoWindowPhase.LIVE -> polymarketTimeLeft(
            endMillis = window.end.toEpochMilli(),
            nowMillis = nowMillis,
        )
        PolymarketCryptoWindowPhase.ENDED -> null
    }

    private fun convertPriceMove(
        priceToBeat: BigDecimal?,
        movedTo: BigDecimal?,
        digits: Int,
    ): TangemPriceChange.State? {
        if (priceToBeat == null || movedTo == null) return null
        val move = movedTo - priceToBeat
        return TangemPriceChange.State(
            value = stringReference(PolymarketCryptoPriceFormat.format(move.abs(), digits)),
            direction = when {
                move.signum() > 0 -> TangemPriceChange.Direction.Up
                move.signum() < 0 -> TangemPriceChange.Direction.Down
                else -> TangemPriceChange.Direction.Neutral
            },
        )
    }

    private fun convertResult(event: PolymarketEvent, winner: PolymarketCryptoWinner?): PolymarketCryptoResultUM {
        winner ?: return PolymarketCryptoResultUM(
            title = resourceReference(R.string.prediction_crypto_determining_winner),
            accent = null,
        )
        val outcomes = event.markets.firstOrNull()?.outcomes.orEmpty()
        return PolymarketCryptoResultUM(
            title = resourceReference(R.string.prediction_crypto_outcome_won, wrappedList(winner.outcome.title)),
            accent = polymarketOutcomeAccent(
                outcomeIndex = outcomes.indexOf(winner.outcome).takeIf { it >= 0 },
                outcome = winner.outcome.title,
            ),
        )
    }

    private fun convertChart(state: PolymarketCryptoEventState.Content, digits: Int): PolymarketCryptoBodyUM.Chart {
        val window = state.windows.window
        val priceToBeat = window.priceToBeat?.takeIf { it.signum() >= 0 }
        val points = chartPointsOf(state.points)
        val referencePrice = priceToBeat?.toDouble() ?: points.lastOrNull()?.price ?: 0.0
        val windowEndMillis = window.end.toEpochMilli()
        val freezeAtMillis = if (state.isPriceStale) {
            points.lastOrNull()?.timestampMillis?.coerceAtMost(windowEndMillis) ?: windowEndMillis
        } else {
            windowEndMillis
        }
        return PolymarketCryptoBodyUM.Chart(
            // The same feed goes on from one window to the next, so the chart starts over only with the feed.
            chartId = window.priceFeed?.run { "$channel:$symbol:$provider:$windowSeconds" } ?: state.windows.shown.id,
            points = points,
            targetPrice = priceToBeat?.toDouble(),
            targetLabel = priceToBeat?.let { price ->
                val target = PolymarketCryptoPriceFormat.format(price, digits)
                resourceReference(R.string.prediction_crypto_target, wrappedList(target))
            } ?: TextReference.EMPTY,
            freezeAtMillis = freezeAtMillis,
            minimumPriceSpan = referencePrice * MINIMUM_PRICE_SPAN_SHARE,
        )
    }

    /** The chart refuses points that are out of order or below zero, so such points are left out. */
    private fun chartPointsOf(source: List<PolymarketCryptoPricePoint>): ImmutableList<PolymarketCryptoChart.Point> {
        if (source === chartSource) return chartPoints
        var lastMillis = Long.MIN_VALUE
        chartSource = source
        chartPoints = source.mapNotNull { point ->
            if (point.timestampMillis <= lastMillis || point.price.signum() < 0) return@mapNotNull null
            lastMillis = point.timestampMillis
            PolymarketCryptoChart.Point(timestampMillis = point.timestampMillis, price = point.price.toDouble())
        }.toImmutableList()
        return chartPoints
    }

    private fun convertTabs(state: PolymarketCryptoEventState.Content): ImmutableList<TangemTabItemUM> {
        val row = state.windows.rowAt(state.nowMillis)
        val keys = if (row.tabs.size < MIN_TABS) {
            emptyList()
        } else {
            row.tabs.map { tab ->
                val endMillis = tab.end.toEpochMilli()
                TabKey(
                    eventId = tab.eventId,
                    label = if (Duration.between(tab.start, tab.end) < DAY) {
                        clockFormat.clock(atMillis = endMillis, nowMillis = state.nowMillis)
                    } else {
                        clockFormat.day(atMillis = endMillis)
                    },
                    isLive = tab.phaseAt(state.nowMillis) == PolymarketCryptoWindowPhase.LIVE,
                    isSelected = tab.eventId == row.selectedId,
                )
            }
        }
        if (keys != tabKeys) {
            tabKeys = keys
            tabs = keys.map { key ->
                TangemTabItemUM.Content(
                    id = key.eventId,
                    label = stringReference(key.label),
                    counter = resourceReference(R.string.prediction_event_live).takeIf { key.isLive },
                    isSelected = key.isSelected,
                    onClick = { onTabClick(key.eventId) },
                )
            }.toImmutableList()
        }
        return tabs
    }

    private fun convertOutcomes(
        state: PolymarketCryptoEventState.Content,
        quickBetAssetId: String?,
        isBalanceHidden: Boolean,
    ): ImmutableList<PolymarketCryptoOutcomeUM> {
        val market = state.windows.shown.markets.firstOrNull()
            ?.takeIf { state.phase != PolymarketCryptoWindowPhase.ENDED }
            ?: return persistentListOf()
        return market.outcomes.mapIndexed { index, outcome ->
            val price = state.quotes[outcome.assetId].buyPrice(restPrice = outcome.probability)
            val options = state.quickBetOptions(outcome.assetId)
            val isMenuOpen = options.isNotEmpty() && outcome.assetId == quickBetAssetId
            PolymarketCryptoOutcomeUM(
                assetId = outcome.assetId,
                title = stringReference(outcome.title),
                price = stringReference(price.formatPolymarketPrice()),
                accent = polymarketOutcomeAccent(outcomeIndex = index, outcome = outcome.title),
                isEnabled = options.isNotEmpty() && !isMenuOpen,
                hasPrediction = state.hasPrediction(assetId = outcome.assetId),
                quickBet = options.takeIf { isMenuOpen }
                    ?.let { PolymarketCryptoQuickBetUMConverter.convert(it, isBalanceHidden) },
            )
        }.toImmutableList()
    }

    private data class TabKey(val eventId: String, val label: String, val isLive: Boolean, val isSelected: Boolean)

    private companion object {
        const val MIN_TABS = 2
        const val INLINE_MOVE_MAX_FRACTION_DIGITS = 4

        /** As on iOS: a move of three hundredths of a percent already fills the chart's height. */
        const val MINIMUM_PRICE_SPAN_SHARE = 0.0003
        val DAY: Duration = Duration.ofDays(1)
    }
}

/** The chart draws a little behind the clock; the price above it is the one the chart has reached. */
private fun List<PolymarketCryptoPricePoint>.priceShownAt(nowMillis: Long): BigDecimal? {
    val shown = lastOrNull { it.timestampMillis <= nowMillis - CRYPTO_CHART_RENDER_DELAY_MILLIS } ?: firstOrNull()
    return shown?.price
}