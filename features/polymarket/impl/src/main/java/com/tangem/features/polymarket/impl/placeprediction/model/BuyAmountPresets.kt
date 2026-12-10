package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.formatPolymarketEnteredAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountFractionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountPresetUM
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.math.RoundingMode

internal object BuyAmountPresets {

    private val AMOUNTS = listOf(BigDecimal(20), BigDecimal(100), BigDecimal(500), BigDecimal(1_000))

    fun create(): ImmutableList<AmountPresetUM> = AMOUNTS.map { amount ->
        AmountPresetUM(label = amount.formatPolymarketEnteredAmount(), amount = amount.toCollateralInput())
    }.toImmutableList()

    /** What Max enters: the balance less the fee of the shown quote, or null when the balance is zero or unknown. */
    fun max(state: PlacePredictionUM): String? {
        val balance = (state.order as? OrderSideUM.Buy)?.balance?.takeIf { it.signum() > 0 } ?: return null

        return BuyAmountCalculator.fraction(
            balance = balance,
            fraction = AmountFractionUM.Max,
            feeRate = BuyAmountCalculator.feeRate(quote = state.quote),
        ).toCollateralInput()
    }

    private fun BigDecimal.toCollateralInput(): String =
        parseBigDecimal(decimals = PolymarketConst.COLLATERAL_DISPLAY_DECIMALS, roundingMode = RoundingMode.DOWN)
}