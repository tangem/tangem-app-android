package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.enteredAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.isBelowMinAmount
import com.tangem.features.polymarket.impl.placeprediction.model.recomputeGate
import com.tangem.utils.transformer.Transformer

internal class SetAmountTransformer(
    private val value: String,
    private val isAmountFromFraction: Boolean = false,
) : Transformer<PlacePredictionUM> {

    override fun transform(prevState: PlacePredictionUM): PlacePredictionUM {
        val newState = prevState.copy(amountValue = value, isAmountFromFraction = isAmountFromFraction)
        val isQuotable = newState.enteredAmount() != null && !newState.isBelowMinAmount()
        val isQuoteDashClearable = prevState.priceError == null &&
            prevState.market.outcomePrice != null &&
            prevState.quote.isPriceDashSource()
        return newState.copy(
            quote = if (isQuotable) QuoteUM.Loading else QuoteUM.Empty,
            market = if (isQuoteDashClearable) {
                newState.market.copy(isPriceUnavailable = false)
            } else {
                newState.market
            },
        ).recomputeGate()
    }

    private fun QuoteUM.isPriceDashSource(): Boolean = this is QuoteUM.Error ||
        this is QuoteUM.Unavailable && status == PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY
}