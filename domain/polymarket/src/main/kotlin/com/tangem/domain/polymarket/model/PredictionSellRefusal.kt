package com.tangem.domain.polymarket.model

sealed interface PredictionSellRefusal {

    data class Held(val position: PolymarketPosition.Open) : PredictionSellRefusal

    data object NotHeld : PredictionSellRefusal

    data object Unread : PredictionSellRefusal
}