package com.tangem.domain.polymarket.model

sealed interface PredictionLiveBuyTermsResult {

    data class Ready(val terms: PolymarketLiveBuyTerms) : PredictionLiveBuyTermsResult

    data object MarketClosed : PredictionLiveBuyTermsResult

    data class Failed(val error: PredictionOrderQuoteError) : PredictionLiveBuyTermsResult
}