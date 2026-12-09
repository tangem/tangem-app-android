package com.tangem.domain.polymarket.model

import java.math.BigDecimal

sealed interface PredictionBalanceRefusal {

    data class CollateralShort(val balance: BigDecimal) : PredictionBalanceRefusal

    data class CollateralEnough(val balance: BigDecimal) : PredictionBalanceRefusal

    data class Position(val position: PolymarketPosition.Open?) : PredictionBalanceRefusal

    data object Unread : PredictionBalanceRefusal
}