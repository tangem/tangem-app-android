package com.tangem.features.polymarket.impl.placeprediction.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.formatSlippagePercent
import com.tangem.utils.StringsSigns.ARROW_RIGHT
import com.tangem.utils.StringsSigns.DASH_SIGN
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Immutable
internal data class PlacePredictionUM(
    val market: MarketHeaderUM,
    val collateral: CollateralUM,
    val order: OrderSideUM,
    val amountValue: String,
    val slippage: SlippageUM,
    val quote: QuoteUM,
    val isMarketAcceptingOrders: Boolean,
    val tradingPermission: TradingPermissionUM,
    val notifications: ImmutableList<PredictionNotificationUM>,
    val amountCaption: AmountCaptionUM? = null,
    val minAmount: BigDecimal? = null,
    val priceError: PriceErrorUM? = null,
    val submit: SubmitUM,
    val placeAction: PlaceActionUM,
    val isAwaitingFunds: Boolean = false,
    val isBalanceHidden: Boolean = false,
    val isAmountFromFraction: Boolean = false,
    val placeButtonStyle: PlaceButtonStyleUM = PlaceButtonStyleUM.HOLD,
    val holdResetKey: Int = 0,
    val isSignerKnown: Boolean = false,
    val isWindowEnded: Boolean = false,
    val liveWindowEventId: String? = null,
) {

    companion object {

        fun initial(side: PredictionOrderSide): PlacePredictionUM = PlacePredictionUM(
            market = MarketHeaderUM(
                title = "",
                imageUrl = null,
                outcomeTitle = TextReference.EMPTY,
                outcomePrice = null,
                resolutionDateMillis = null,
            ),
            collateral = CollateralUM(tokenSymbol = ""),
            order = when (side) {
                PredictionOrderSide.BUY -> OrderSideUM.Buy(balance = null, hasSufficientBalance = false)
                PredictionOrderSide.SELL -> OrderSideUM.Sell(
                    position = SellPositionUM.Loading,
                    proceeds = SharesProceedsUM.Loading,
                    balance = null,
                )
            },
            amountValue = "",
            slippage = SlippageUM.of(percent = DEFAULT_SLIPPAGE_PERCENT),
            quote = QuoteUM.Empty,
            isMarketAcceptingOrders = true,
            tradingPermission = TradingPermissionUM.Checking,
            notifications = persistentListOf(),
            submit = SubmitUM.Idle,
            placeAction = PlaceActionUM.Unavailable,
        )
    }
}

/**
 * The sum to quote, or `null` while what the user typed is not one yet.
 *
 * Anything below a cent is not one — the BFF normalises it to zero and answers `400` — except the sale of a whole
 * position, which the BFF quotes at the position's own precision so that no remainder is left behind.
 */
internal fun PlacePredictionUM.enteredAmount(): BigDecimal? =
    amountValue.parseBigDecimalOrNull()?.takeIf { it >= MIN_QUOTABLE_AMOUNT || isWholePosition(amount = it) }

private fun PlacePredictionUM.isWholePosition(amount: BigDecimal): Boolean {
    val position = (order as? OrderSideUM.Sell)?.position as? SellPositionUM.Held ?: return false
    return amount.signum() > 0 && amount.compareTo(position.available) == 0
}

internal val MIN_QUOTABLE_AMOUNT: BigDecimal = BigDecimal("0.01")

internal fun PlacePredictionUM.canQuote(): Boolean = when (val order = order) {
    is OrderSideUM.Buy -> true
    is OrderSideUM.Sell -> order.position is SellPositionUM.Held
}

/**
 * Whether the screen has a sum the BFF would price. A screen that has none still has a market, so the price
 * keeps being polled rather than the screen freezing on the last figures it read.
 */
internal fun PlacePredictionUM.isQuotable(): Boolean = enteredAmount() != null && canQuote() && !isBelowMinAmount()

/**
 * A price is a property of the market, not of the position, so it is still worth polling while the position
 * is on its way — but not once reading it has failed, since then the screen has nothing to price.
 */
internal fun PlacePredictionUM.canPollPrice(): Boolean = when (val order = order) {
    is OrderSideUM.Buy -> true
    is OrderSideUM.Sell -> when (order.position) {
        SellPositionUM.Loading,
        is SellPositionUM.Held,
        -> true
        SellPositionUM.NotHeld,
        SellPositionUM.Unreadable,
        -> false
    }
}

internal val PlacePredictionUM.isReadyToPlace: Boolean
    get() = placeAction == PlaceActionUM.Ready

internal val PlacePredictionUM.isPlaceButtonEnabled: Boolean
    get() = isReadyToPlace && isSignerKnown

internal val PlacePredictionUM.balanceShortfall: PaymentAmountErrorUM?
    get() = (amountCaption as? AmountCaptionUM.Shortfall)?.error

internal fun PlacePredictionUM.isTradable(): Boolean =
    isMarketAcceptingOrders && PredictionNotificationUM.MarketClosed !in notifications

internal fun PlacePredictionUM.feeBreakdownQuote(): QuoteUM.Content? =
    (quote as? QuoteUM.Content)?.takeIf { submit is SubmitUM.Idle }

internal fun PlacePredictionUM.orderTotal(): BigDecimal? = (quote as? QuoteUM.Content)?.total

internal fun PlacePredictionUM.canShowFeeBreakdown(): Boolean = feeBreakdownQuote() != null

internal fun PlacePredictionUM.isBelowMinAmount(): Boolean {
    val entered = enteredAmount() ?: return false
    val minAmount = minAmount ?: return false

    return entered < minAmount
}

@Immutable
internal data class MarketHeaderUM(
    val title: String,
    val imageUrl: String?,
    val outcomeTitle: TextReference,
    val outcomePrice: String?,
    val resolutionDateMillis: Long?,
    val outcomeAccent: PolymarketOutcomeAccent = PolymarketOutcomeAccent.Neutral,
    val isPriceUnavailable: Boolean = false,
    val entryPrice: String? = null,
) {

    fun priceLabel(): String? {
        val livePrice = when {
            isPriceUnavailable -> DASH_SIGN
            outcomePrice != null -> outcomePrice
            else -> return null
        }
        val entryPricePrefix = entryPrice?.let { "$it $ARROW_RIGHT " }.orEmpty()

        return "$entryPricePrefix$livePrice"
    }

    fun resolutionDay(): String? = resolutionDateMillis?.let { millis ->
        Instant.ofEpochMilli(millis)
            .atOffset(ZoneOffset.UTC)
            .toLocalDate()
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

@Immutable
internal sealed interface AmountCaptionUM {

    sealed interface Error : AmountCaptionUM

    data class ToWin(val payout: BigDecimal) : AmountCaptionUM

    data class Shortfall(val error: PaymentAmountErrorUM, val payout: BigDecimal?) : AmountCaptionUM.Error

    data class BelowMinimum(val minAmount: BigDecimal) : AmountCaptionUM.Error
}

internal enum class PaymentAmountErrorUM(val text: TextReference) {
    NotEnoughForBet(text = resourceReference(R.string.prediction_place_insufficient_balance_prediction)),
    NotEnoughForFees(text = resourceReference(R.string.prediction_place_insufficient_balance_fees)),
}

@Immutable
internal data class CollateralUM(val tokenSymbol: String)

@Immutable
internal sealed interface OrderSideUM {

    data class Buy(
        val balance: BigDecimal?,
        val hasSufficientBalance: Boolean,
        val isAddFundsEnabled: Boolean = false,
    ) : OrderSideUM

    data class Sell(
        val position: SellPositionUM,
        val proceeds: SharesProceedsUM,
        val balance: BigDecimal?,
    ) : OrderSideUM
}

/** What the read of the position behind a sell came back with. */
@Immutable
internal sealed interface SellPositionUM {

    data object Loading : SellPositionUM

    /** @property available the whole held position, at the on-chain share precision */
    data class Held(val available: BigDecimal) : SellPositionUM

    data object NotHeld : SellPositionUM

    data object Unreadable : SellPositionUM
}

internal val SellPositionUM.availableOrZero: BigDecimal
    get() = (this as? SellPositionUM.Held)?.available ?: BigDecimal.ZERO

internal val OrderSideUM.side: PredictionOrderSide
    get() = when (this) {
        is OrderSideUM.Buy -> PredictionOrderSide.BUY
        is OrderSideUM.Sell -> PredictionOrderSide.SELL
    }

internal val OrderSideUM.balance: BigDecimal?
    get() = when (this) {
        is OrderSideUM.Buy -> balance
        is OrderSideUM.Sell -> balance
    }

internal enum class TradingPermissionUM { Checking, Unknown, Allowed, Restricted }

internal enum class PriceErrorUM { MarketClosed, EmptyBook, Unknown }

@Immutable
internal data class SlippageUM(val percent: BigDecimal, val isDefault: Boolean) {

    companion object {

        fun of(percent: BigDecimal): SlippageUM = SlippageUM(
            percent = percent,
            isDefault = percent.compareTo(DEFAULT_SLIPPAGE_PERCENT) == 0,
        )
    }
}

internal fun SlippageUM.label(): TextReference {
    val formatted = percent.formatSlippagePercent()

    return if (isDefault) {
        resourceReference(R.string.prediction_place_slippage_default, wrappedList(formatted))
    } else {
        stringReference(formatted)
    }
}

@Immutable
internal sealed interface QuoteUM {

    data object Empty : QuoteUM

    data object Loading : QuoteUM

    /**
     * @property expected the leg the user receives at the average price — shares on a buy, collateral on a sell
     */
    data class Content(
        val status: PredictionQuoteStatus,
        val expected: BigDecimal,
        val feeTotal: BigDecimal,
        val total: BigDecimal,
        val signable: SignableQuoteUM,
    ) : QuoteUM

    data class Unavailable(val status: PredictionQuoteStatus, val expected: BigDecimal? = null) : QuoteUM

    data class Error(val reason: QuoteErrorUM) : QuoteUM
}

internal enum class QuoteErrorUM { Network, Unknown }

@Immutable
internal data class SignableQuoteUM(
    val quote: PredictionOrderQuote,
    val request: PredictionOrderQuoteRequest,
    val receivedAtMillis: Long,
    val isLiveBookQuote: Boolean = false,
) {

    val assetId: String
        get() = request.assetId
}

internal fun QuoteUM.payout(): BigDecimal? = (this as? QuoteUM.Content)?.expected

internal fun QuoteUM.isMarketClosed(): Boolean =
    (this as? QuoteUM.Unavailable)?.status == PredictionQuoteStatus.MARKET_CLOSED

@Immutable
internal sealed interface SubmitUM {

    data object Idle : SubmitUM

    data object Signing : SubmitUM

    data object Posting : SubmitUM

    data object AwaitingFill : SubmitUM

    data class Result(val result: PlaceResultUM) : SubmitUM
}

internal val SubmitUM.canAcceptQuote: Boolean
    get() = this is SubmitUM.Idle

@Immutable
internal sealed interface PlaceActionUM {

    data object Unavailable : PlaceActionUM

    data object Ready : PlaceActionUM
}