package com.tangem.features.polymarket.impl.common.positions

import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PredictionOrderSide
import java.math.BigDecimal

/** @property sizeBefore what was held when the order went out: an answer of that size is not of the fill */
internal data class PolymarketAwaitedFill(val side: PredictionOrderSide, val sizeBefore: BigDecimal) {

    fun isShownBy(position: PolymarketPosition.Open?): Boolean {
        val size = position?.size ?: BigDecimal.ZERO
        return when (side) {
            PredictionOrderSide.BUY -> size > sizeBefore
            PredictionOrderSide.SELL -> size < sizeBefore
        }
    }
}