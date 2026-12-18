package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketResolutionStatus
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.common.outcomeAccent
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.isQuotable
import com.tangem.features.polymarket.impl.placeprediction.model.SharesCalculator
import com.tangem.features.polymarket.impl.placeprediction.model.recomputeGate
import com.tangem.utils.transformer.Transformer
import java.math.BigDecimal

internal class SetPositionTransformer(
    private val position: PolymarketPosition.Open,
    private val outcomePresentation: PolymarketOutcomePresentation? = null,
) : Transformer<PlacePredictionUM> {

    override fun transform(prevState: PlacePredictionUM): PlacePredictionUM {
        val order = prevState.order as? OrderSideUM.Sell ?: return prevState
        val available = SharesCalculator.available(held = position.size)
        val isResolved = position.resolutionStatus == PolymarketResolutionStatus.RESOLVED

        val updated = prevState.copy(
            market = prevState.market.copy(
                title = position.title,
                imageUrl = position.iconUrl,
                outcomeTitle = outcomePresentation?.title
                    ?: prevState.shownOutcomeTitle()
                    ?: stringReference(position.outcome),
                outcomeAccent = outcomePresentation?.accent ?: prevState.shownOutcomeAccent() ?: position.outcomeAccent,
                outcomePrice = prevState.market.outcomePrice
                    ?: position.curPrice.formatPolymarketPrice(isResolved = isResolved),
                entryPrice = position.avgPrice.formatPolymarketPrice(isResolved = isResolved),
            ),
            order = order.copy(position = SellPositionUM.Held(available = available)),
            amountValue = prevState.amountValue.orWholePosition(available = available),
            isMarketAcceptingOrders = position.isAcceptingOrders,
        )
        val quote = if (updated.quote is QuoteUM.Empty && updated.isQuotable() && !updated.isWindowEnded) {
            QuoteUM.Loading
        } else {
            updated.quote
        }
        return updated.copy(quote = quote).recomputeGate()
    }

    private fun PlacePredictionUM.shownOutcomeTitle(): TextReference? =
        market.outcomeTitle.takeUnless { it == TextReference.EMPTY }

    private fun PlacePredictionUM.shownOutcomeAccent(): PolymarketOutcomeAccent? =
        market.outcomeAccent.takeIf { shownOutcomeTitle() != null }

    private fun String.orWholePosition(available: BigDecimal): String = when {
        isNotBlank() || available.signum() <= 0 -> this
        else -> available.toPlainString()
    }
}