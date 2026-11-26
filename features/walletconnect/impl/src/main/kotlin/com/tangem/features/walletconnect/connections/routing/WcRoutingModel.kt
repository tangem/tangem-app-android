package com.tangem.features.walletconnect.connections.routing

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.tangem.common.routing.AppRoute
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.navigation.Router
import com.tangem.data.card.sdk.CardSdkProvider
import com.tangem.domain.mcp.McpRequestService
import com.tangem.domain.walletconnect.WcPairService
import com.tangem.domain.walletconnect.WcRequestService
import com.tangem.domain.walletconnect.model.WcBitcoinMethodName
import com.tangem.domain.walletconnect.model.WcEthMethodName
import com.tangem.domain.walletconnect.model.WcMethodName
import com.tangem.domain.walletconnect.model.WcSolanaMethodName
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.disclaimer.api.components.DisclaimerFeatureEntry
import com.tangem.features.welcome.WelcomeFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.*
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

@ModelScoped
internal class WcRoutingModel @Inject constructor(
    private val requestService: WcRequestService,
    private val pairService: WcPairService,
    private val mcpRequestService: McpRequestService,
    private val cardSdkProvider: CardSdkProvider,
    override val dispatchers: CoroutineDispatcherProvider,
    router: Router,
) : Model() {

    val innerRouter = WcRouter(slotNavigation = SlotNavigation(), fallBackRouter = router)

    private val isSlotEmpty = MutableStateFlow(true)
    private val permittedAppRoute = MutableStateFlow(false)

    init {
        setupQueue()
    }

    fun onSlotEmpty() {
        TangemLogger.d("WC Queue: onSlotEmpty() called")
        isSlotEmpty.update { true }
    }

    private fun setupQueue() {
        val requestFlow = requestService.wcRequest
            .map { (methodName, rawRequest) ->
                when (methodName) {
                    WcEthMethodName.EthSign,
                    WcEthMethodName.PersonalSign,
                    WcEthMethodName.SignTypeData,
                    WcEthMethodName.SignTypeDataV4,
                    WcSolanaMethodName.SignMessage,
                    WcBitcoinMethodName.SignMessage,
                    -> {
                        WcInnerRoute.SignMessage(rawRequest)
                    }
                    WcEthMethodName.AddEthereumChain,
                    -> {
                        WcInnerRoute.AddNetwork(rawRequest)
                    }
                    WcEthMethodName.SwitchEthereumChain,
                    -> {
                        WcInnerRoute.SwitchNetwork(rawRequest)
                    }
                    WcEthMethodName.SignTransaction,
                    WcEthMethodName.SendTransaction,
                    WcSolanaMethodName.SignTransaction,
                    WcSolanaMethodName.SignAndSendTransaction,
                    WcSolanaMethodName.SendAllTransaction,
                    WcBitcoinMethodName.SendTransfer,
                    WcBitcoinMethodName.SignPsbt,
                    -> {
                        WcInnerRoute.Send(rawRequest)
                    }
                    WcBitcoinMethodName.GetAccountAddresses,
                    -> {
                        WcInnerRoute.GetAddresses(rawRequest)
                    }
                    is WcMethodName.Unsupported,
                    -> {
                        WcInnerRoute.UnsupportedMethodAlert
                    }
                }
            }

        val pairFlow = pairService.pairFlow
            .map { request -> WcInnerRoute.Pair(request) }

        val mcpFlow = mcpRequestService.requestFlow
            .map { request -> WcInnerRoute.McpRequestRoute(request) }

        merge(requestFlow, pairFlow, mcpFlow)
            .onEach { configuration ->
                TangemLogger.d("WC Queue: Received configuration $configuration, waiting for queue ready")
                awaitQueueReady()
                TangemLogger.d("WC Queue: Queue ready, pushing configuration")
                isSlotEmpty.update { false }
                innerRouter.push(configuration)
            }
            .launchIn(modelScope)
    }

    private suspend fun awaitQueueReady() = combine(
        isSlotEmpty,
        permittedAppRoute,
        cardSdkProvider.sdk.uiVisibility(),
    ) { isSlotEmpty, permittedAppRoute, isCardSdkVisible ->
        val isReady = isSlotEmpty && permittedAppRoute && !isCardSdkVisible
        TangemLogger.d(
            "WC Queue: isSlotEmpty=$isSlotEmpty, permittedAppRoute=$permittedAppRoute, " +
                "isCardSdkVisible=$isCardSdkVisible, ready=$isReady",
        )
        isReady
    }.first { it }

    fun onAppRouteChange(appRoute: FeatureEntry) {
        permittedAppRoute.value = when (appRoute) {
            AppRoute.Initial,
            is WelcomeFeatureEntry,
            is DisclaimerFeatureEntry,
            is StoriesFeatureEntry,
            -> {
                innerRouter.pop()
                false
            }
            else -> true
        }
    }
}