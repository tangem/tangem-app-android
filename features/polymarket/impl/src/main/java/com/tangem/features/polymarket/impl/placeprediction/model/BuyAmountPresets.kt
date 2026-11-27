package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.formatPolymarketEnteredAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountFractionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.MIN_QUOTABLE_AMOUNT
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.math.RoundingMode

internal object BuyAmountPresets {

    private val AMOUNTS = listOf(BigDecimal(100), BigDecimal(500), BigDecimal(1_000), BigDecimal(5_000))

    fun create(): ImmutableList<AmountPresetUM> = AMOUNTS.map { amount ->
        AmountPresetUM(label = amount.formatPolymarketEnteredAmount(), amount = amount.toCollateralInput())
    }.toImmutableList()

    /** What Max enters: the balance less the fee of the shown quote, or null when that buys nothing. */
    fun max(state: PlacePredictionUM): String? {
        val balance = (state.order as? OrderSideUM.Buy)?.balance ?: return null

        return BuyAmountCalculator.fraction(
            balance = balance,
            fraction = AmountFractionUM.Max,
            feeRate = BuyAmountCalculator.feeRate(quote = state.quote),
        ).takeIf { it >= MIN_QUOTABLE_AMOUNT }?.toCollateralInput()
    }

    private fun BigDecimal.toCollateralInput(): String =
        parseBigDecimal(decimals = PolymarketConst.COLLATERAL_DISPLAY_DECIMALS, roundingMode = RoundingMode.DOWN)
}