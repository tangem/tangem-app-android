package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountCaptionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PaymentAmountErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceActionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionNotificationUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PriceErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SharesProceedsUM
import com.tangem.features.polymarket.impl.placeprediction.entity.enteredAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.isBelowMinAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.payout
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.entity.TradingPermissionUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal

internal object PlacePredictionNotificationsFactory {

    fun build(state: PlacePredictionUM): ImmutableList<PredictionNotificationUM> = buildList {
        if (state.isAwaitingFunds && state.order is OrderSideUM.Buy) add(PredictionNotificationUM.AwaitingFunds)

        if (!state.isMarketAcceptingOrders || state.isWindowEnded) add(PredictionNotificationUM.MarketClosed)

        addAll(state.quoteNotifications())

        when (state.priceError) {
            PriceErrorUM.MarketClosed -> add(PredictionNotificationUM.MarketClosed)
            PriceErrorUM.Unknown -> add(PredictionNotificationUM.PriceFailed)
            PriceErrorUM.EmptyBook,
            null,
            -> Unit
        }

        when (state.tradingPermission) {
            TradingPermissionUM.Restricted -> add(PredictionNotificationUM.RegionRestricted)
            TradingPermissionUM.Unknown -> add(PredictionNotificationUM.RegionUnknown)
            TradingPermissionUM.Checking,
            TradingPermissionUM.Allowed,
            -> Unit
        }

        val order = state.order
        if (order is OrderSideUM.Sell) {
            when (order.position) {
                SellPositionUM.NotHeld,
                SellPositionUM.Unreadable,
                -> add(PredictionNotificationUM.PositionUnavailable)
                SellPositionUM.Loading,
                is SellPositionUM.Held,
                -> Unit
            }
        }
    }.distinct().toImmutableList()

    private fun PlacePredictionUM.quoteNotifications(): List<PredictionNotificationUM> = when (quote) {
        is QuoteUM.Content -> when (quote.status) {
            PredictionQuoteStatus.PARTIAL -> listOf(PredictionNotificationUM.PartialFill)
            PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE -> belowMinOrderNotifications()
            else -> emptyList()
        }
        is QuoteUM.Unavailable -> when (quote.status) {
            PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY -> listOf(PredictionNotificationUM.NoLiquidity)
            PredictionQuoteStatus.MARKET_CLOSED -> listOf(PredictionNotificationUM.MarketClosed)
            else -> emptyList()
        }
        is QuoteUM.Error -> listOf(PredictionNotificationUM.QuoteFailed)
        QuoteUM.Empty, is QuoteUM.Loading -> emptyList()
    }

    private fun PlacePredictionUM.belowMinOrderNotifications(): List<PredictionNotificationUM> = when {
        order is OrderSideUM.Buy && !isBelowMinAmount() -> listOf(PredictionNotificationUM.BelowMinOrder)
        else -> emptyList()
    }
}

/**
 * The single place the primary button is gated.
 *
 * Every transformer ends with this, so the notifications and the button can never disagree with the state
 * that produced them. Nothing else — no model, no composable — may compute `placeAction`: the
 * flow this one is modelled on gates its button from three places, one of them outside the notifications.
 */
internal fun PlacePredictionUM.recomputeGate(): PlacePredictionUM {
    val entered = enteredAmount()
    val isBelowMinAmount = isBelowMinAmount()

    val priced = when (val order = order) {
        is OrderSideUM.Buy -> pricedBuy(order = order, entered = entered, isBelowMinAmount = isBelowMinAmount)
        is OrderSideUM.Sell -> pricedSell(order = order)
    }
    val notifications = PlacePredictionNotificationsFactory.build(state = priced)

    val isPlaceableApartFromQuote = notifications.none { it.isBlocking } &&
        !isBelowMinAmount &&
        submit is SubmitUM.Idle &&
        tradingPermission == TradingPermissionUM.Allowed &&
        priced.order.allowsPlacing(entered = entered)

    val placeAction = when {
        !isPlaceableApartFromQuote -> PlaceActionUM.Unavailable
        quote is QuoteUM.Content && priced.order.isPlaceable(status = quote.status) -> PlaceActionUM.Ready
        else -> PlaceActionUM.Unavailable
    }

    return priced.copy(notifications = notifications, placeAction = placeAction)
}

private fun OrderSideUM.isPlaceable(status: PredictionQuoteStatus): Boolean = when (this) {
    is OrderSideUM.Buy -> status.isPlaceable
    is OrderSideUM.Sell -> status.isPlaceableForSell
}

private fun OrderSideUM.allowsPlacing(entered: BigDecimal?): Boolean = when (this) {
    is OrderSideUM.Buy -> hasSufficientBalance
    is OrderSideUM.Sell -> position is SellPositionUM.Held &&
        entered != null &&
        entered > BigDecimal.ZERO &&
        entered <= position.available
}

private fun PlacePredictionUM.pricedBuy(
    order: OrderSideUM.Buy,
    entered: BigDecimal?,
    isBelowMinAmount: Boolean,
): PlacePredictionUM {
    val required = (quote as? QuoteUM.Content)?.total ?: entered
    val balance = order.balance
    val hasSufficientBalance = required != null && balance != null && balance >= required

    return copy(
        order = order.copy(hasSufficientBalance = hasSufficientBalance),
        amountCaption = buyCaption(
            entered = entered,
            required = required,
            balance = balance,
            isBelowMinAmount = isBelowMinAmount,
        ),
    )
}

private fun PlacePredictionUM.pricedSell(order: OrderSideUM.Sell): PlacePredictionUM = copy(
    order = order.copy(proceeds = sharesProceeds()),
    amountCaption = null,
)

private fun PlacePredictionUM.sharesProceeds(): SharesProceedsUM = when {
    (order as? OrderSideUM.Sell)?.position is SellPositionUM.Loading -> SharesProceedsUM.Loading
    quote is QuoteUM.Loading -> SharesProceedsUM.Loading
    quote is QuoteUM.Content -> SharesProceedsUM.Content(expected = quote.expected)
    quote is QuoteUM.Unavailable -> quote.expected?.let(SharesProceedsUM::Content) ?: SharesProceedsUM.Unavailable
    else -> SharesProceedsUM.Unavailable
}

private fun PlacePredictionUM.buyCaption(
    entered: BigDecimal?,
    required: BigDecimal?,
    balance: BigDecimal?,
    isBelowMinAmount: Boolean,
): AmountCaptionUM? {
    val error = paymentAmountError(entered = entered, required = required, balance = balance)
    val minAmount = minAmount

    return when {
        error != null -> AmountCaptionUM.Shortfall(error = error, payout = quote.payout())
        isBelowMinAmount && minAmount != null -> AmountCaptionUM.BelowMinimum(minAmount = minAmount)
        else -> quote.payout()?.let(AmountCaptionUM::ToWin)
    }
}

private fun paymentAmountError(
    entered: BigDecimal?,
    required: BigDecimal?,
    balance: BigDecimal?,
): PaymentAmountErrorUM? = when {
    balance == null || entered == null -> null
    entered > balance -> PaymentAmountErrorUM.NotEnoughForBet
    required != null && required > balance -> PaymentAmountErrorUM.NotEnoughForFees
    else -> null
}