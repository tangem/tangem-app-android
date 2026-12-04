package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.utils.transformer.Transformer

internal class SetOutcomePresentationTransformer(
    private val presentation: PolymarketOutcomePresentation,
) : Transformer<PlacePredictionUM> {

    override fun transform(prevState: PlacePredictionUM): PlacePredictionUM = prevState.copy(
        market = prevState.market.copy(
            outcomeTitle = presentation.title ?: prevState.market.outcomeTitle,
            outcomeAccent = presentation.accent ?: prevState.market.outcomeAccent,
        ),
    )
}