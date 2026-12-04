package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketLiveBuyTerms
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PredictionLiveBuyTermsResult
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import java.math.BigDecimal

class GetPredictionLiveBuyTermsUseCase(
    private val repository: PolymarketRepository,
    private val getQuote: GetPredictionOrderQuoteUseCase,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        market: PolymarketMarket,
        request: PredictionOrderQuoteRequest,
    ): PredictionLiveBuyTermsResult {
        val unusable = PredictionLiveBuyTermsResult.Failed(
            PredictionOrderQuoteError.Unknown(null, "Missing or unusable buy terms"),
        )
        val conditionId = market.conditionId ?: return unusable
        if (market.version == PolymarketMarketVersion.UNKNOWN) return unusable
        val info = repository.getClobMarketInfo(conditionId)
            .fold({ return PredictionLiveBuyTermsResult.Failed(it) }, { it })
        val reference = request.copy(amount = maxOf(request.amount, REFERENCE_AMOUNT))
        val quote = getQuote(userWalletId, reference).fold({ return PredictionLiveBuyTermsResult.Failed(it) }, { it })
        if (quote.status == PredictionQuoteStatus.MARKET_CLOSED) return PredictionLiveBuyTermsResult.MarketClosed
        if (quote.version != market.version) return unusable
        return PolymarketLiveBuyTerms.from(quote, info)?.let(PredictionLiveBuyTermsResult::Ready) ?: unusable
    }

    private companion object {
        val REFERENCE_AMOUNT = BigDecimal("100")
    }
}