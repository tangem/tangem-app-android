package com.tangem.features.tokenreceive.helper.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.route.ReceiveHelperRoute
import com.tangem.features.tokenreceive.helper.ui.ReceiveHelperContentModal
import com.tangem.features.tokenreceive.impl.R

internal class ReceiveHelperComponent(
    appComponentContext: AppComponentContext,
    private val params: Params,
) : AppComponentContext by appComponentContext, ComposableBottomSheetComponent {

    private val stackNavigation = StackNavigation<ReceiveHelperRoute>()

    private val contentStack = childStack(
        key = "ReceiveHelperStack",
        source = stackNavigation,
        serializer = ReceiveHelperRoute.serializer(),
        initialConfiguration = ReceiveHelperRoute.ChooseExchange,
        handleBackButton = false,
        childFactory = ::screenChild,
    )

    @Composable
    override fun BottomSheet() {
        val stack by contentStack.subscribeAsState()
        ReceiveHelperContentModal(
            title = stack.active.configuration.title(),
            isBackShown = stack.backStack.isNotEmpty(),
            contentStack = stack,
            onCloseClick = ::dismiss,
            onBackClick = ::onBack,
        )
    }

    override fun dismiss() = params.onDismiss()

    private fun onBack() {
        if (contentStack.value.backStack.isEmpty()) dismiss() else stackNavigation.pop()
    }

    private fun screenChild(route: ReceiveHelperRoute, componentContext: ComponentContext): ComposableContentComponent =
        when (route) {
            ReceiveHelperRoute.ChooseExchange -> ChooseExchangeComponent(
                appComponentContext = childByContext(componentContext),
                params = ChooseExchangeComponent.Params(
                    onExchangeClick = { exchange -> stackNavigation.pushNew(ReceiveHelperRoute.Instruction(exchange)) },
                ),
            )
            is ReceiveHelperRoute.Instruction -> ReceiveHelperInstructionComponent(
                appComponentContext = childByContext(componentContext),
                params = ReceiveHelperInstructionComponent.Params(
                    config = params.config,
                    tokenName = params.tokenName,
                    address = params.address,
                    exchange = route.exchange,
                ),
            )
        }

    private fun ReceiveHelperRoute.title(): TextReference = when (this) {
        ReceiveHelperRoute.ChooseExchange -> resourceReference(R.string.receive_helper_choose_exchange_title)
        is ReceiveHelperRoute.Instruction -> when (exchange) {
            ReceiveHelperExchange.Other -> resourceReference(R.string.receive_helper_other_instruction_title)
            else -> resourceReference(R.string.receive_helper_instruction_title, wrappedList(exchange.exchangeName))
        }
    }

    data class Params(
        val config: TokenReceiveConfig,
        val tokenName: String,
        val address: String,
        val onDismiss: () -> Unit,
    )
}