package com.tangem.features.walletconnect.connections.routing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.subscribe
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.mcp.api.McpComponentFactory
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorBlockComponent
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorComponent
import com.tangem.features.walletconnect.components.WcRoutingComponent
import com.tangem.features.walletconnect.connections.components.AlertsComponent
import com.tangem.features.walletconnect.connections.components.AlertsComponent.AlertType.*
import com.tangem.features.walletconnect.connections.components.WcPairComponent
import com.tangem.features.walletconnect.transaction.components.addresses.WcGetAddressesComponent
import com.tangem.features.walletconnect.transaction.components.chain.WcAddNetworkContainerComponent
import com.tangem.features.walletconnect.transaction.components.chain.WcSwitchNetworkComponent
import com.tangem.features.walletconnect.transaction.components.common.WcTransactionModelParams
import com.tangem.features.walletconnect.transaction.components.send.WcSendTransactionContainerComponent
import com.tangem.features.walletconnect.transaction.components.sign.WcSignTransactionContainerComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

@Suppress("UnusedPrivateMember")
internal class DefaultWcRoutingComponent @AssistedInject constructor(
    @Assisted private val appComponentContext: AppComponentContext,
    @Assisted params: Unit,
    private val feeSelectorBlockComponentFactory: FeeSelectorBlockComponent.Factory,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
    private val feeSelectorComponentFactory: FeeSelectorComponent.Factory,
    private val mcpComponentFactory: McpComponentFactory,
) : AppComponentContext by appComponentContext, WcRoutingComponent {

    private val model: WcRoutingModel = getOrCreateModel()

    private val slot: Value<ChildSlot<WcInnerRoute, ComposableContentComponent>> = childSlot(
        source = model.innerRouter.slotNavigation,
        serializer = WcInnerRoute.serializer(),
        childFactory = ::childFactory,
    )

    init {
        slot.subscribe(lifecycle) { slot -> if (slot.child == null) model.onSlotEmpty() }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val slot by slot.subscribeAsState()
        val child = slot.child ?: return

        // Consecutive children of the same type (e.g. Send -> Send) share one call site, so without a key
        // Compose keeps the previous child's remembered state (collectAsStateWithLifecycle) for a frame.
        // Keyed by instance rather than configuration: singleton routes yield equal configurations
        key(child.instance) {
            child.instance.Content(modifier)
        }
    }

    override fun onAppRouteChange(appRoute: FeatureEntry) {
        model.onAppRouteChange(appRoute)
    }

    private fun childFactory(config: WcInnerRoute, componentContext: ComponentContext): ComposableContentComponent {
        val childContext = childByContext(
            componentContext = componentContext,
            router = model.innerRouter,
        )
        return when (config) {
            is WcInnerRoute.SignMessage -> WcSignTransactionContainerComponent(
                appComponentContext = childContext,
                params = WcTransactionModelParams(config.rawRequest),
            )
            is WcInnerRoute.AddNetwork -> WcAddNetworkContainerComponent(
                appComponentContext = childContext,
                params = WcTransactionModelParams(config.rawRequest),
            )
            is WcInnerRoute.SwitchNetwork -> WcSwitchNetworkComponent(
                appComponentContext = childContext,
                params = WcTransactionModelParams(config.rawRequest),
            )
            is WcInnerRoute.GetAddresses -> WcGetAddressesComponent(
                appComponentContext = childContext,
                params = WcTransactionModelParams(config.rawRequest),
            )
            is WcInnerRoute.Send -> WcSendTransactionContainerComponent(
                appComponentContext = childContext,
                params = WcTransactionModelParams(config.rawRequest),
                feeSelectorBlockComponentFactory = feeSelectorBlockComponentFactory,
                feeSelectorComponentFactory = feeSelectorComponentFactory,
            )
            is WcInnerRoute.Pair -> WcPairComponent(
                appComponentContext = childContext,
                portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
                params = WcPairComponent.Params(
                    request = config.request,
                ),
            )
            is WcInnerRoute.UnsupportedMethodAlert -> AlertsComponent(
                childContext,
                AlertsComponent.Params(
                    alertType = UnsupportedMethod { model.innerRouter.pop() },
                ),
            )
            is WcInnerRoute.WcDappDisconnected -> AlertsComponent(
                childContext,
                AlertsComponent.Params(
                    alertType = WcDisconnected { model.innerRouter.pop() },
                ),
            )
            is WcInnerRoute.TangemUnsupportedNetwork -> AlertsComponent(
                childContext,
                AlertsComponent.Params(
                    alertType = TangemUnsupportedNetwork(config.networkName) { model.innerRouter.pop() },
                ),
            )
            is WcInnerRoute.RequiredAddNetwork -> AlertsComponent(
                childContext,
                AlertsComponent.Params(
                    alertType = RequiredAddNetwork(config.networkName) { model.innerRouter.pop() },
                ),
            )
            is WcInnerRoute.RequiredReconnectWithNetwork -> AlertsComponent(
                childContext,
                AlertsComponent.Params(
                    alertType = RequiredReconnectWithNetwork(config.networkName) { model.innerRouter.pop() },
                ),
            )
            is WcInnerRoute.McpRequestRoute -> mcpComponentFactory
                .create(context = childContext, request = config.request)
        }
    }

    @AssistedFactory
    interface Factory : WcRoutingComponent.Factory {
        override fun create(context: AppComponentContext, params: Unit): DefaultWcRoutingComponent
    }
}