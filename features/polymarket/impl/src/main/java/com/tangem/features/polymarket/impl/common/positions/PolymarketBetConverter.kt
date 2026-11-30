package com.tangem.features.polymarket.impl.common.positions

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.common.formatPolymarketShares
import com.tangem.features.polymarket.impl.common.toPolymarketPnlDirection
import com.tangem.utils.StringsSigns.DASH_SIGN
import com.tangem.utils.StringsSigns.MINUS
import com.tangem.utils.StringsSigns.PLUS
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

internal object PolymarketBetConverter {

    private const val PERCENT_FRACTION_DIGITS = 2

    fun convert(
        market: PolymarketMarket,
        assetId: String,
        outcome: TextReference,
        accent: PolymarketOutcomeAccent,
        held: PolymarketHeldOutcomes,
    ): PolymarketBetUM? {
        val position = held.positions[assetId]
        if (assetId in held.confirming) {
            return PolymarketBetUM(
                marketId = market.id,
                assetId = assetId,
                outcome = outcome,
                accent = accent,
                shares = position?.let { shares(it.size) },
                value = PolymarketBetUM.Value.Status(resourceReference(R.string.prediction_crypto_confirming_order)),
                cashOut = resourceReference(R.string.prediction_cash_out),
                isCashOutEnabled = false,
            )
        }
        position ?: return null

        val bid = held.bestBids[assetId]?.takeIf { it.signum() > 0 }
        return PolymarketBetUM(
            marketId = market.id,
            assetId = assetId,
            outcome = outcome,
            accent = accent,
            shares = shares(position.size),
            value = value(position = position, price = bid ?: position.curPrice?.takeIf { it.signum() > 0 }),
            cashOut = bid?.let { price ->
                resourceReference(
                    R.string.prediction_crypto_cash_out_amount,
                    wrappedList((position.size * price).formatPolymarketMoney()),
                )
            } ?: resourceReference(R.string.prediction_cash_out),
            isCashOutEnabled = position.canCashOut(market),
        )
    }

    fun PolymarketHeldShares.canCashOut(market: PolymarketMarket): Boolean = size.signum() > 0 &&
        market.isAcceptingOrders && market.status != PolymarketStatus.CLOSED &&
        market.status != PolymarketStatus.ARCHIVED && market.outcomes.any { it.assetId == id.assetId }

    private fun shares(size: BigDecimal): TextReference =
        resourceReference(R.string.prediction_match_card_shares, wrappedList(size.formatPolymarketShares()))

    private fun value(position: PolymarketHeldShares, price: BigDecimal?): PolymarketBetUM.Value {
        price ?: return PolymarketBetUM.Value.Status(stringReference(DASH_SIGN))

        val valueText = (position.size * price).formatPolymarketMoney()
        val avgPrice = position.avgPrice?.takeIf { it.signum() > 0 }
            ?: return PolymarketBetUM.Value.Change(
                TangemPriceChange.State(stringReference(valueText), TangemPriceChange.Direction.Neutral),
            )

        val profit = (position.size * (price - avgPrice))
            .setScale(PolymarketConst.COLLATERAL_DISPLAY_DECIMALS, RoundingMode.HALF_UP)
        val ratio = if (profit.signum() == 0) {
            BigDecimal.ZERO
        } else {
            (price - avgPrice).divide(avgPrice, MathContext.DECIMAL64)
        }
        val sign = when (ratio.signum()) {
            1 -> PLUS
            -1 -> MINUS
            else -> ""
        }
        val percent = ratio.abs().format {
            percent(minFractionDigits = PERCENT_FRACTION_DIGITS, maxFractionDigits = PERCENT_FRACTION_DIGITS)
        }
        return PolymarketBetUM.Value.Change(
            TangemPriceChange.State(
                value = stringReference("$valueText ($sign$percent)"),
                direction = profit.toPolymarketPnlDirection(),
            ),
        )
    }
}