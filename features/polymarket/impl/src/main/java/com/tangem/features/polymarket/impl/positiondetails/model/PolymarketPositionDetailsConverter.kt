package com.tangem.features.polymarket.impl.positiondetails.model

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionResult
import com.tangem.domain.polymarket.model.PolymarketResolutionStatus
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.common.formatPolymarketShares
import com.tangem.features.polymarket.impl.common.formatPolymarketVolume
import com.tangem.features.polymarket.impl.common.formatSlippagePercent
import com.tangem.features.polymarket.impl.common.outcomeAccent
import com.tangem.features.polymarket.impl.common.resolvePositionOutcomePresentation
import com.tangem.features.polymarket.impl.common.toBadgeStatus
import com.tangem.features.polymarket.impl.common.toBubbleVariant
import com.tangem.features.polymarket.impl.common.toPolymarketPnl
import com.tangem.features.polymarket.impl.common.toPolymarketPnlDirection
import com.tangem.features.polymarket.impl.common.toResolutionSourceUM
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Content
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Notice
import com.tangem.features.polymarket.impl.soccer.model.displayIconUrl
import com.tangem.utils.StringsSigns.PLUS
import com.tangem.utils.converter.Converter
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal class PolymarketPositionDetailsConverter :
    Converter<PolymarketPositionDetailsConverter.Input, Content.Data> {

    override fun convert(value: Input): Content.Data {
        val position = value.position
        val matchingEvent = value.event?.takeIf { it.id == position.eventId }
        val matchingMatch = value.match?.takeIf { position.parentEventId != null }
        val isResolved = position.resolutionStatus == PolymarketResolutionStatus.RESOLVED
        val entryPrice = position.avgPrice.formatPolymarketPrice(isResolved = isResolved)
        val currentPrice = position.curPrice.formatPolymarketPrice(isResolved = isResolved)
        val positionIconUrl = position.iconUrl?.takeIf(String::isNotBlank)
        val outcomePresentation = resolveOutcomePresentation(position, matchingEvent, matchingMatch)
        val outcomeAccent = outcomePresentation?.accent ?: position.outcomeAccent

        return Content.Data(
            summary = PolymarketPositionDetailsUM.Summary(
                title = stringReference(position.title),
                iconUrl = positionIconUrl ?: matchingMatch?.displayIconUrl ?: matchingEvent?.displayIconUrl,
                pnl = TangemPriceChange.State(
                    value = resourceReference(
                        R.string.common_crypto_fiat_format,
                        wrappedList(
                            position.percentPnl.abs().formatSlippagePercent(),
                            position.cashPnl.abs().formatPolymarketMoney(),
                        ),
                    ),
                    direction = when (position.cashPnl.signum()) {
                        -1 -> TangemPriceChange.Direction.Down
                        1 -> TangemPriceChange.Direction.Up
                        else -> TangemPriceChange.Direction.Neutral
                    },
                ),
                currentValue = stringReference(position.currentValue.formatPolymarketMoney()),
                outcomeLabel = stringReference(outcomePresentation?.title ?: position.outcome),
                outcomeVariant = outcomeAccent.toBubbleVariant(),
                payout = position.size.takeIf { position.hasPayoutEstimate }
                    ?.let { stringReference(it.formatPolymarketMoney()) },
            ),
            event = event(position = position, event = matchingEvent, match = matchingMatch),
            metrics = PolymarketPositionDetailsUM.Metrics(
                quantity = stringReference(position.size.formatPolymarketShares()),
                priceChanges = stringReference("$entryPrice → $currentPrice"),
                unrealizedPnl = position.cashPnl.toPolymarketPnl(),
                realizedPnl = stringReference(position.realizedPnl.signedMoney()),
            ),
            information = PolymarketPositionDetailsUM.Information(
                invested = stringReference(position.initialValue.formatPolymarketMoney()),
                status = resourceReference(statusLabel(position)),
                resolutionSource = position.resolutionSource.toResolutionSourceUM(),
                endDate = position.endDate?.let {
                    stringReference(it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
                },
            ),
            phaseTwo = phaseTwo(position = position, outcomeAccent = outcomeAccent),
            notice = when (position.resolutionStatus) {
                PolymarketResolutionStatus.PENDING_RESOLUTION, PolymarketResolutionStatus.PROPOSED -> Notice.Pending
                PolymarketResolutionStatus.DISPUTED -> Notice.Disputed
                else -> null
            },
        )
    }

    private fun phaseTwo(
        position: PolymarketPosition.Open,
        outcomeAccent: PolymarketOutcomeAccent,
    ): PolymarketPositionDetailsUM.PhaseTwo {
        val roundedCashPnl = position.cashPnl.setScale(
            PolymarketConst.COLLATERAL_DISPLAY_DECIMALS,
            RoundingMode.HALF_UP,
        )
        val pnlDirection = roundedCashPnl.toPolymarketPnlDirection()
        val pnlValue = if (pnlDirection == TangemPriceChange.Direction.Neutral) {
            stringReference(BigDecimal.ZERO.formatPredictionPricePercent())
        } else {
            resourceReference(
                R.string.common_crypto_fiat_format,
                wrappedList(
                    position.percentPnl.abs().formatSlippagePercent(),
                    roundedCashPnl.abs().formatPolymarketMoney(),
                ),
            )
        }
        return PolymarketPositionDetailsUM.PhaseTwo(
            outcomeBadgeStatus = outcomeAccent.toBadgeStatus(),
            currentValue = PolymarketPositionDetailsUM.CurrentValue(
                value = stringReference(position.currentValue.formatPolymarketMoney()),
                pnl = TangemPriceChange.State(value = pnlValue, direction = pnlDirection),
            ),
            payout = phaseTwoPayout(position),
            priceRange = PolymarketPositionDetailsUM.PriceRange(
                minLabel = stringReference(BigDecimal.ZERO.formatPredictionPricePercent()),
                maxLabel = stringReference(BigDecimal.ONE.formatPredictionPricePercent()),
                bought = priceMark(position.avgPrice),
                now = priceMark(position.curPrice),
            ),
            realizedPnl = position.realizedPnl.toPolymarketPnl()
                .takeUnless { it.direction == TangemPriceChange.Direction.Neutral },
        )
    }

    private fun phaseTwoPayout(position: PolymarketPosition.Open): PolymarketPositionDetailsUM.Payout? {
        if (!position.hasPayoutEstimate) return null
        val profitAmount = (position.size - position.initialValue)
            .setScale(PolymarketConst.COLLATERAL_DISPLAY_DECIMALS, RoundingMode.HALF_UP)
        val profit = if (profitAmount.signum() > 0) {
            resourceReference(R.string.prediction_positions_profit_amount, wrappedList(profitAmount.signedMoney()))
        } else {
            null
        }
        return PolymarketPositionDetailsUM.Payout(
            value = stringReference(position.size.formatPolymarketMoney()),
            profit = profit,
        )
    }

    private fun priceMark(price: BigDecimal): PolymarketPositionDetailsUM.PriceMark {
        val displayed = price.coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
            .setScale(PRICE_RANGE_SCALE, RoundingMode.HALF_UP)
        return PolymarketPositionDetailsUM.PriceMark(
            position = displayed.toFloat(),
            label = stringReference(displayed.formatPredictionPricePercent()),
        )
    }

    private fun BigDecimal.formatPredictionPricePercent(): String = format {
        percent(minFractionDigits = 0)
    }

    private fun resolveOutcomePresentation(
        position: PolymarketPosition.Open,
        event: PolymarketEvent?,
        match: PolymarketSoccerEvent?,
    ): PolymarketOutcomePresentation? = match?.resolvePositionOutcomePresentation(position)
        ?: event?.resolvePositionOutcomePresentation(position)

    private fun statusLabel(position: PolymarketPosition.Open): Int = when (position.resolutionStatus) {
        PolymarketResolutionStatus.OPEN -> R.string.prediction_positions_open
        PolymarketResolutionStatus.PENDING_RESOLUTION,
        PolymarketResolutionStatus.PROPOSED,
        PolymarketResolutionStatus.UNKNOWN,
        -> R.string.prediction_positions_pending
        PolymarketResolutionStatus.DISPUTED -> R.string.prediction_positions_disputed
        PolymarketResolutionStatus.RESOLVED -> settlementLabel(position.result)
    }

    private fun settlementLabel(result: PolymarketPositionResult?): Int = when (result) {
        PolymarketPositionResult.WON -> R.string.prediction_positions_won
        PolymarketPositionResult.LOST -> R.string.prediction_positions_lost
        PolymarketPositionResult.SPLIT -> R.string.prediction_positions_split
        PolymarketPositionResult.UNKNOWN, null -> R.string.prediction_positions_unknown
    }

    private fun event(
        position: PolymarketPosition.Open,
        event: PolymarketEvent?,
        match: PolymarketSoccerEvent?,
    ): PolymarketPositionDetailsUM.Event? {
        val fallbackIcon = position.iconUrl?.takeIf(String::isNotBlank)
        return when {
            event != null -> PolymarketPositionDetailsUM.Event(
                title = stringReference(event.title),
                iconUrl = event.displayIconUrl ?: fallbackIcon,
                volume = event.volume?.let { stringReference(it.formatPolymarketVolume()) },
            )
            match != null -> PolymarketPositionDetailsUM.Event(
                title = stringReference(match.title),
                iconUrl = match.displayIconUrl ?: fallbackIcon,
                volume = match.volume?.let { stringReference(it.formatPolymarketVolume()) },
            )
            else -> position.eventTitle?.let { title ->
                PolymarketPositionDetailsUM.Event(
                    title = stringReference(title),
                    iconUrl = fallbackIcon,
                    volume = null,
                )
            }
        }
    }

    private fun BigDecimal.signedMoney(): String {
        val prefix = if (setScale(2, RoundingMode.HALF_UP).signum() > 0) PLUS else ""
        return prefix + formatPolymarketMoney()
    }

    data class Input(
        val position: PolymarketPosition.Open,
        val event: PolymarketEvent? = null,
        val match: PolymarketSoccerEvent? = null,
    )

    private companion object {
        const val PRICE_RANGE_SCALE = 4
    }
}

private val PolymarketEvent.displayIconUrl: String?
    get() = iconUrl?.takeIf(String::isNotBlank) ?: imageUrl?.takeIf(String::isNotBlank)

private val PolymarketPosition.Open.hasPayoutEstimate: Boolean
    get() = resolutionStatus != PolymarketResolutionStatus.RESOLVED && result == null && !isRedeemable

internal val PolymarketPosition.Open.isMarketTradable: Boolean
    get() = resolutionStatus == PolymarketResolutionStatus.OPEN && isAcceptingOrders

internal val PolymarketPosition.Open.canClosePosition: Boolean
    get() = marketId != null && size.signum() > 0

internal val PolymarketPosition.Open.hasStatusNotice: Boolean
    get() = resolutionStatus == PolymarketResolutionStatus.PENDING_RESOLUTION ||
        resolutionStatus == PolymarketResolutionStatus.PROPOSED ||
        resolutionStatus == PolymarketResolutionStatus.DISPUTED