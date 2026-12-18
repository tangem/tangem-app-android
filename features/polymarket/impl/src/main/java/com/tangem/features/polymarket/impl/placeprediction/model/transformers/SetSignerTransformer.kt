package com.tangem.features.polymarket.impl.placeprediction.model.transformers

import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionSigner
import com.tangem.utils.transformer.Transformer

internal class SetSignerTransformer(private val signer: PlacePredictionSigner) : Transformer<PlacePredictionUM> {

    override fun transform(prevState: PlacePredictionUM): PlacePredictionUM {
        if (prevState.submit !is SubmitUM.Idle) return prevState

        return prevState.copy(
            placeButtonStyle = signer.style,
            isSignerKnown = signer !is PlacePredictionSigner.Pending,
        )
    }
}