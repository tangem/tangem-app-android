package com.tangem.features.tokenreceive.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.decompose.navigation.inner.InnerRouter
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.tokenreceive.TokenReceiveComponent
import com.tangem.features.tokenreceive.helper.component.ReceiveHelperComponent
import com.tangem.features.tokenreceive.model.TokenReceiveModel
import com.tangem.features.tokenreceive.route.TokenReceiveRoutes
import com.tangem.features.tokenreceive.ui.TokenReceiveContentModal
import com.tangem.features.tokenreceive.ui.TokenReceiveContentSheet
import com.tangem.lib.crypto.receiveNetworkLabel
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.serialization.builtins.serializer

internal class DefaultTokenReceiveComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: TokenReceiveComponent.Params,
) : TokenReceiveComponent, AppComponentContext by appComponentContext {

    private val model: TokenReceiveModel = getOrCreateModel(params)
    private val isModalPresentation = model.isNewScreenShown
    private val innerRouter = InnerRouter<TokenReceiveRoutes>(
        stackNavigation = model.stackNavigation,
        popCallback = { onChildBack() },
    )

    private val contentStack = childStack(
        key = "TokenReceiveFlowStack",
        source = model.stackNavigation,
        serializer = TokenReceiveRoutes.serializer(),
        initialConfiguration = getInitialConfig(model.params.config.shouldShowWarning),
        handleBackButton = false,
        childFactory = ::screenChild,
    )

    private val receiveHelperSlot = childSlot(
        source = model.receiveHelperNavigation,
        serializer = String.serializer(),
        key = "TokenReceiveHelperSlot",
        handleBackButton = false,
    ) { address, componentContext ->
        ReceiveHelperComponent(
            appComponentContext = childByContext(componentContext),
            params = ReceiveHelperComponent.Params(
                config = model.params.config,
                tokenName = model.getTokenName(),
                address = address,
                callback = model,
            ),
        )
    }

    @Composable
    override fun BottomSheet() {
        // The helper sheet is dismissed only once the pushed support chat has fully covered Receive: dismissing it
        // in the push callback makes it vanish in view mid-transition. Any other disposal is a no-op in the model.
        DisposableEffect(Unit) { onDispose(model::onBottomSheetLeftComposition) }
        val content by contentStack.subscribeAsState()
        val receiveHelper by receiveHelperSlot.subscribeAsState()
        if (isModalPresentation) {
            TokenReceiveContentModal(
                contentStack = content,
                onShareClick = ::onShareClick,
                onCloseClick = ::dismiss,
                onBackClick = ::onChildBack,
            )
        } else {
            TokenReceiveContentSheet(
                route = content.active.configuration,
                onCloseClick = ::dismiss,
                onBackClick = ::onChildBack,
                contentStack = content,
            )
        }
        receiveHelper.child?.instance?.BottomSheet()
    }

    override fun dismiss() = model.params.onDismiss()

    private fun onShareClick() {
        (contentStack.value.active.instance as? TokenReceiveScreenComponent)?.onShareClick()
    }

    private fun onChildBack() {
        when (contentStack.value.active.configuration) {
            is TokenReceiveRoutes.QrCode -> model.stackNavigation.pop()
            TokenReceiveRoutes.ReceiveAssets,
            TokenReceiveRoutes.Warning,
            -> dismiss()
        }
    }

    private fun screenChild(
        config: TokenReceiveRoutes,
        componentContext: ComponentContext,
    ): ComposableContentComponent {
        val appComponentContext = childByContext(
            componentContext = componentContext,
            router = innerRouter,
        )
        val params = model.params
        return when (config) {
            is TokenReceiveRoutes.QrCode -> TokenReceiveQrCodeComponent(
                appComponentContext = appComponentContext,
                params = TokenReceiveQrCodeComponent.TokenReceiveQrCodeParams(
                    type = params.config.type,
                    cryptoCurrency = params.config.cryptoCurrency,
                    address = model.state.value.addresses.find { it.value == config.address } ?: error(
                        "Address has to be there",
                    ),
                    callback = model,
                    onDismiss = ::dismiss,
                ),
            )
            TokenReceiveRoutes.ReceiveAssets -> if (isModalPresentation) {
                TokenReceiveScreenComponent(
                    appComponentContext = appComponentContext,
                    params = TokenReceiveScreenComponent.Params(
                        config = params.config,
                        tokenName = model.getTokenName(),
                        receiveState = model.state,
                        warnings = model.warnings,
                        callback = model,
                    ),
                )
            } else {
                TokenReceiveAssetsComponent(
                    appComponentContext = appComponentContext,
                    params = TokenReceiveAssetsComponent.TokenReceiveAssetsParams(
                        addresses = model.state.value.addresses,
                        callback = model,
                        onDismiss = ::dismiss,
                        notificationConfigs = model.state.value.notificationConfigs,
                        shouldShowMemoDisclaimer = params.config.shouldShowMemoDisclaimer,
                        fullName = params.config.cryptoCurrency.network.name,
                        tokenName = model.getTokenName(),
                        currencyIconState = model.state.value.iconState,
                    ),
                )
            }
            TokenReceiveRoutes.Warning -> TokenReceiveWarningComponent(
                appComponentContext = appComponentContext,
                params = TokenReceiveWarningComponent.TokenReceiveWarningParams(
                    iconState = model.state.value.iconState,
                    callback = model,
                    onDismiss = ::dismiss,
                    network = params.config.cryptoCurrency.network,
                    networkLabel = params.config.cryptoCurrency.receiveNetworkLabel().takeIf { isModalPresentation },
                ),
            )
        }
    }

    private fun getInitialConfig(shouldShowWarning: Boolean): TokenReceiveRoutes {
        return if (shouldShowWarning) {
            TokenReceiveRoutes.Warning
        } else {
            TokenReceiveRoutes.ReceiveAssets
        }
    }

    @AssistedFactory
    interface Factory : TokenReceiveComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: TokenReceiveComponent.Params,
        ): DefaultTokenReceiveComponent
    }
}

internal interface TokenReceiveModelCallback :
    TokenReceiveAssetsComponent.TokenReceiveAssetsModelCallback,
    TokenReceiveScreenComponent.ModelCallback,
    TokenReceiveQrCodeComponent.TokenReceiveQrCodeModelCallback,
    TokenReceiveWarningComponent.TokenReceiveWarningModelCallback,
    ReceiveHelperComponent.ModelCallback