package com.tangem.features.polymarket.impl.history.model

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketActivity
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.history.ui.state.PolymarketActivityRowUM
import com.tangem.features.polymarket.impl.history.ui.state.PolymarketActivityRowUM.Type
import com.tangem.features.polymarket.impl.history.ui.state.PolymarketActivitySubtitleUM
import com.tangem.features.polymarket.impl.history.ui.state.PolymarketHistoryUM.DateGroup
import com.tangem.utils.StringsSigns.DOT
import com.tangem.utils.StringsSigns.MINUS
import com.tangem.utils.StringsSigns.PLUS
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal class PolymarketActivityUMConverter(
    private val clock: Clock = Clock.systemDefaultZone(),
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG),
) {

    fun convert(
        items: List<PolymarketActivity>,
        onActivityClick: ((PolymarketActivity) -> Unit)? = null,
    ): ImmutableList<DateGroup> {
        val today = LocalDate.now(clock)
        return items.sortedByDescending { it.occurredAt }
            .groupBy { it.occurredAt.atZone(clock.zone).toLocalDate() }
            .map { (date, activities) ->
                DateGroup(
                    id = date.toString(),
                    title = if (date == today) {
                        resourceReference(R.string.common_today)
                    } else {
                        stringReference(dateFormatter.format(date))
                    },
                    activities = activities.map { activity ->
                        convertRow(activity, onActivityClick)
                    }.toImmutableList(),
                )
            }.toImmutableList()
    }

    private fun convertRow(
        activity: PolymarketActivity,
        onActivityClick: ((PolymarketActivity) -> Unit)?,
    ): PolymarketActivityRowUM {
        val type = activity.rowType()
        return PolymarketActivityRowUM(
            id = activity.id,
            type = type,
            title = type.title(),
            subtitle = activity.rowSubtitle(),
            amount = stringReference(type.rowAmount(activity.amount)),
            iconUrl = activity.historyIconUrl,
            onClick = onActivityClick?.let { { it(activity) } },
        )
    }

    private fun Type.rowAmount(amount: BigDecimal): String {
        val displayed = amount.abs().setScale(PolymarketConst.COLLATERAL_DISPLAY_DECIMALS, RoundingMode.HALF_UP)
        if (displayed.signum() <= 0) return MINUS
        val money = displayed.formatPolymarketMoney()
        return when (this) {
            Type.LOST -> MINUS
            Type.BOUGHT, Type.WITHDRAWN -> "$MINUS $money"
            Type.SOLD, Type.FUNDS_ADDED, Type.REDEEMED, Type.SPLIT -> "$PLUS $money"
        }
    }
}

internal fun PolymarketActivity.rowType(): Type = when (type) {
    PolymarketActivity.Type.BUY -> Type.BOUGHT
    PolymarketActivity.Type.SELL -> Type.SOLD
    PolymarketActivity.Type.DEPOSIT -> Type.FUNDS_ADDED
    PolymarketActivity.Type.WITHDRAW -> Type.WITHDRAWN
    PolymarketActivity.Type.REDEEM -> when (redeemResult) {
        PolymarketActivity.RedeemResult.LOST -> Type.LOST
        PolymarketActivity.RedeemResult.SPLIT -> Type.SPLIT
        PolymarketActivity.RedeemResult.WON, null -> Type.REDEEMED
    }
}

internal fun Type.title() = resourceReference(
    when (this) {
        Type.BOUGHT -> R.string.prediction_history_bought
        Type.SOLD -> R.string.prediction_history_sold
        Type.FUNDS_ADDED -> R.string.prediction_history_funds_added
        Type.WITHDRAWN -> R.string.transaction_history_withdrawn
        Type.REDEEMED -> R.string.prediction_history_redeemed
        Type.LOST -> R.string.prediction_positions_lost
        Type.SPLIT -> R.string.prediction_positions_split
    },
)

internal val PolymarketActivity.marketTitle: String
    get() = market?.title?.takeIf(String::isNotBlank) ?: market?.event?.title.orEmpty()

internal val PolymarketActivity.historyIconUrl: String?
    get() = sequenceOf(market?.icon, market?.image, market?.event?.icon, market?.event?.image)
        .firstOrNull { !it.isNullOrBlank() }

private fun PolymarketActivity.rowSubtitle(): PolymarketActivitySubtitleUM {
    val hash = transactionHash?.takeIf(String::isNotBlank)
    val isWon = redeemResult == PolymarketActivity.RedeemResult.WON
    val outcome = market?.outcome?.takeIf(String::isNotBlank)
    return when {
        marketTitle.isBlank() && hash != null -> PolymarketActivitySubtitleUM.TransactionHash(hash)
        marketTitle.isBlank() -> PolymarketActivitySubtitleUM.Plain(stringReference(marketTitle))
        isWon -> PolymarketActivitySubtitleUM.Plain(
            resourceReference(R.string.prediction_history_won_description, wrappedList(marketTitle)),
        )
        outcome != null -> PolymarketActivitySubtitleUM.Plain(stringReference("$outcome $DOT $marketTitle"))
        else -> PolymarketActivitySubtitleUM.Plain(stringReference(marketTitle))
    }
}