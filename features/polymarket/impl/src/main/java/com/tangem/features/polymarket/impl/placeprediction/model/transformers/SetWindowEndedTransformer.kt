package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.model.recomputeGate
import com.tangem.utils.transformer.Transformer

/**
 * Closes the form once the crypto Up/Down window of the order has ended. The backend goes on reporting such a
 * market as accepting orders, so the end is kept apart from what the market and the position say of themselves:
 * reading either again must not open the form.
 *
 * @property liveWindowEventId event of the window that is live now, when it is known; an id already on screen stays
 */
internal class SetWindowEndedTransformer(private val liveWindowEventId: String?) : Transformer<PlacePredictionUM> {

    override fun transform(prevState: PlacePredictionUM): PlacePredictionUM = prevState.copy(
        isWindowEnded = true,
        liveWindowEventId = liveWindowEventId ?: prevState.liveWindowEventId,
        quote = if (prevState.quote is QuoteUM.Loading) QuoteUM.Empty else prevState.quote,
    ).recomputeGate()
}