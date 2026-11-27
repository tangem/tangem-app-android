package com.tangem.features.tokenreceive.helper.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.model.ChooseExchangeModel
import com.tangem.features.tokenreceive.helper.ui.ChooseExchangeContent

internal class ChooseExchangeComponent(
    appComponentContext: AppComponentContext,
    params: Params,
) : AppComponentContext by appComponentContext, ReceiveHelperPage {

    private val model: ChooseExchangeModel = getOrCreateModel(params = params)

    @Composable
    override fun Content(contentPadding: PaddingValues, modifier: Modifier) {
        ChooseExchangeContent(state = model.state, contentPadding = contentPadding, modifier = modifier)
    }

    data class Params(val callback: ModelCallback)

    fun interface ModelCallback {
        fun onExchangeClick(exchange: ReceiveHelperExchange)
    }
}