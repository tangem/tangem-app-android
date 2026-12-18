package com.tangem.domain.polymarket.model

import java.math.BigDecimal

sealed interface PredictionBuyRefusal {

    data class CollateralShort(val balance: BigDecimal) : PredictionBuyRefusal

    data class CollateralEnough(val balance: BigDecimal) : PredictionBuyRefusal

    data object Unread : PredictionBuyRefusal
}