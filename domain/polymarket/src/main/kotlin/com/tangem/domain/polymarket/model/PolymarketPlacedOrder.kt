package com.tangem.domain.polymarket.model

import java.math.BigDecimal

data class PolymarketPlacedOrder(
    val conditionId: String?,
    val assetId: String,
    val side: PredictionOrderSide,
    val shares: BigDecimal?,
    val fill: Fill,
) {

    sealed interface Fill {

        data object Unconfirmed : Fill

        data class Confirmed(val isPositionClosed: Boolean) : Fill
    }
}