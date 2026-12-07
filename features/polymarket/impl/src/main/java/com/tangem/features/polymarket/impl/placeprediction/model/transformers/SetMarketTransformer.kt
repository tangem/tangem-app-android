package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketOutcome
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.endInstantOrNull
import com.tangem.features.polymarket.impl.common.formatPolymarketPrice
import com.tangem.features.polymarket.impl.common.polymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.spreadOutcomePresentation
import com.tangem.features.polymarket.impl.placeprediction.entity.MarketHeaderUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.model.recomputeGate
import com.tangem.utils.transformer.Transformer

/**
 * Fills the header the user reads before paying.
 *
 * Seeds the price with the outcome's probability. Price polling updates it with the best ask while the amount
 * is empty; a placeable quote updates it with the average execution price after an amount is entered.
 * A market that reports no probability keeps the initial caption empty rather than printing it as free.
 */
internal class SetMarketTransformer(
    private val market: PolymarketMarket,
    private val outcome: PolymarketOutcome,
    private val outcomePresentation: PolymarketOutcomePresentation? = null,
) : Transformer<PlacePredictionUM> {

    override fun transform(prevState: PlacePredictionUM): PlacePredictionUM {
        val presentation = outcomePresentation ?: market.spreadOutcomePresentation(outcome)
        return prevState.copy(
            market = MarketHeaderUM(
                title = market.title,
                imageUrl = market.imageUrl?.takeIf(String::isNotBlank) ?: market.iconUrl?.takeIf(String::isNotBlank),
                outcomeTitle = presentation?.title ?: stringReference(outcome.title),
                outcomeAccent = presentation?.accent ?: polymarketOutcomeAccent(
                    outcomeIndex = market.outcomes.indexOf(outcome).takeIf { it >= 0 },
                    outcome = outcome.title,
                ),
                outcomePrice = outcome.probability?.formatPolymarketPrice(),
                resolutionDateMillis = market.endInstantOrNull()?.toEpochMilli(),
            ),
            isMarketAcceptingOrders = market.isAcceptingOrders,
        ).recomputeGate()
    }
}