package com.tangem.features.mcp.impl.pair

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.backStack
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.decompose.navigation.inner.InnerRouter
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.mcp.impl.R
import com.tangem.features.mcp.impl.pair.model.McpPairModel
import com.tangem.features.mcp.impl.pair.model.McpPairRoutes
import com.tangem.features.mcp.impl.pair.ui.McpPairBottomSheet
import com.tangem.features.pushnotifications.api.utils.getPushPermissionOrNull
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Container of the MCP pairing flow. Unlike the WalletConnect pairing flow, every destination lives
 * inside a single bottom sheet: the sheet shell stays put while [contentStack] swaps its content.
 */
internal class McpPairComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: Params,
    portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
) : AppComponentContext by appComponentContext, ComposableContentComponent {

    private val model: McpPairModel = getOrCreateModel(params)

    private val innerRouter = InnerRouter<McpPairRoutes>(
        stackNavigation = model.stackNavigation,
        popCallback = { onBack() },
    )

    private val agentInfoComponent = McpAgentInfoComponent(
        appComponentContext = child(key = "mcpAgentInfo", router = innerRouter),
        model = model,
    )

    private val successComponent = McpSuccessComponent(
        appComponentContext = child(key = "mcpSuccess", router = innerRouter),
        model = model,
    )

    private val linkWalletComponent = McpLinkWalletComponent(
        appComponentContext = child(key = "mcpLinkWallet", router = innerRouter),
        model = model,
    )

    private val portfolioSelectorComponent: PortfolioSelectorComponent by lazy {
        portfolioSelectorComponentFactory.create(
            context = child(key = "mcpPortfolioSelector", router = innerRouter),
            params = PortfolioSelectorComponent.Params(
                portfolioFetcher = model.portfolioFetcher,
                controller = model.selectorController,
                settings = PortfolioSelectorComponent.Settings(isWalletSelectionOnly = true),
            ),
        )
    }

    private val contentStack = childStack(
        key = "mcpPairStack",
        source = model.stackNavigation,
        serializer = McpPairRoutes.serializer(),
        initialConfiguration = McpPairRoutes.AgentInfo,
        handleBackButton = true,
        childFactory = { config, _ -> contentChild(config) },
    )

    init {
        // Picks up notifications enabled in the OS settings the warning sent the user to.
        lifecycle.doOnResume { model.onResume() }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val stack by contentStack.subscribeAsState()
        val state by model.uiState.collectAsStateWithLifecycle()

        RequestPushPermissionEffect()

        BackHandler(onBack = ::onBack)
        McpPairBottomSheet(
            stack = stack,
            state = state,
            title = title(route = stack.active.configuration),
            onBack = ::onBack,
            onDismiss = ::onDismiss,
        )
    }

    @Composable
    private fun title(route: McpPairRoutes): TextReference = when (route) {
        McpPairRoutes.AgentInfo -> resourceReference(R.string.wc_new_connection)
        McpPairRoutes.PortfolioSelector -> portfolioSelectorComponent.title.collectAsStateWithLifecycle().value
        McpPairRoutes.Success -> TextReference.EMPTY
        McpPairRoutes.LinkWallet -> TextReference.EMPTY
    }

    @Composable
    private fun RequestPushPermissionEffect() {
        val permissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
            onResult = { model.onPushPermissionResult() },
        )

        LaunchedEffect(Unit) {
            model.requestPushPermission.collect {
                val permission = getPushPermissionOrNull()
                // Below Android 13 there is no runtime permission, so the OS settings are the only way out.
                if (permission == null) model.onPushPermissionResult() else permissionLauncher.launch(permission)
            }
        }
    }

    private fun onBack() {
        when {
            contentStack.value.active.configuration == McpPairRoutes.LinkWallet -> model.onWalletLinkDismiss()
            contentStack.backStack.isEmpty() -> model.onClose()
            else -> model.stackNavigation.pop()
        }
    }

    private fun onDismiss() {
        if (contentStack.value.active.configuration == McpPairRoutes.LinkWallet) {
            model.onWalletLinkDismiss()
        } else {
            model.onClose()
        }
    }

    private fun contentChild(config: McpPairRoutes): ComposableContentComponent = when (config) {
        McpPairRoutes.AgentInfo -> agentInfoComponent
        McpPairRoutes.PortfolioSelector -> portfolioSelectorComponent
        McpPairRoutes.Success -> successComponent
        McpPairRoutes.LinkWallet -> linkWalletComponent
    }

    internal data class Params(val request: McpRequest.Pair)

    @AssistedFactory
    interface Factory {
        fun create(context: AppComponentContext, params: Params): McpPairComponent
    }
}