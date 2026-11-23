package com.tangem.features.tokenreceive.helper.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.component.ChooseExchangeComponent
import com.tangem.features.tokenreceive.helper.ui.state.ChooseExchangeItemUM
import com.tangem.features.tokenreceive.helper.ui.state.ChooseExchangeUM
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM
import com.tangem.features.tokenreceive.impl.R
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.toImmutableList
import javax.inject.Inject

@ModelScoped
internal class ChooseExchangeModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<ChooseExchangeComponent.Params>()

    val state = ChooseExchangeUM(
        items = ReceiveHelperExchange.entries.map { exchange ->
            ChooseExchangeItemUM(
                title = if (exchange == ReceiveHelperExchange.Other) {
                    resourceReference(R.string.common_other)
                } else {
                    stringReference(exchange.exchangeName)
                },
                icon = exchange.icon(),
                onClick = { params.callback.onExchangeClick(exchange) },
            )
        }.toImmutableList(),
    )
}

internal fun ReceiveHelperExchange.icon(): ReceiveHelperExchangeIconUM = when (this) {
    ReceiveHelperExchange.Other -> ReceiveHelperExchangeIconUM.More
    else -> ReceiveHelperExchangeIconUM.Letter(exchangeName.take(1))
}