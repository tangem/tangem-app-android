package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionRoute
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject

@ModelScoped
internal class PlacePredictionSlippageModel @Inject constructor(
    paramsContainer: ParamsContainer,
    router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<PlacePredictionRoute.Slippage>()

    val picker = PlacePredictionSlippagePicker(onConfirm = params.onConfirm, onClose = { router.pop() })
        .apply { start(percent = params.value) }
}