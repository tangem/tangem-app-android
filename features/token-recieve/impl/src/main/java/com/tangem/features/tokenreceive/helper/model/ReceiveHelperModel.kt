package com.tangem.features.tokenreceive.helper.model

import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.pushNew
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.component.ChooseExchangeComponent
import com.tangem.features.tokenreceive.helper.component.ReceiveHelperComponent
import com.tangem.features.tokenreceive.helper.component.ReceiveHelperInstructionComponent
import com.tangem.features.tokenreceive.helper.route.ReceiveHelperRoute
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import javax.inject.Inject

@ModelScoped
internal class ReceiveHelperModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model(), ChooseExchangeComponent.ModelCallback, ReceiveHelperInstructionComponent.ModelCallback {

    val params = paramsContainer.require<ReceiveHelperComponent.Params>()

    val stackNavigation = StackNavigation<ReceiveHelperRoute>()

    override fun onExchangeClick(exchange: ReceiveHelperExchange) {
        stackNavigation.pushNew(ReceiveHelperRoute.Instruction(exchange))
    }

    override fun onNeedHelpClick() = params.callback.onNeedHelpClick()

    fun dismiss() = params.callback.onReceiveHelperDismiss()
}