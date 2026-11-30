package com.tangem.features.walletconnect.connections.model

import android.net.Uri
import arrow.core.getOrElse
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.components.appbar.models.TopAppBarButtonUM
import com.tangem.core.ui.components.dropdownmenu.TangemDropdownMenuItem
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.themedColor
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.account.supplier.MultiAccountListSupplier
import com.tangem.domain.mcp.McpRequestService
import com.tangem.domain.mcp.models.McpRequest
import com.tangem.domain.mcp.models.McpSession
import com.tangem.domain.mcp.models.analytics.analyticsAgentName
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.mcp.repository.McpSessionsLce
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.qrscanning.models.QrResultSource
import com.tangem.domain.qrscanning.models.SourceType
import com.tangem.domain.qrscanning.usecases.ListenToQrScanningUseCase
import com.tangem.domain.walletconnect.ConnectionsAnalyticEvents
import com.tangem.domain.walletconnect.WcPairService
import com.tangem.domain.walletconnect.model.WcPairRequest
import com.tangem.domain.walletconnect.model.WcSession
import com.tangem.domain.walletconnect.usecase.WcSessionsUseCase
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.domain.walletconnect.usecase.disconnect.WcDisconnectUseCase
import com.tangem.feature.qrscanning.QrScanningFeatureEntry
import com.tangem.features.mcp.api.deeplink.McpDeepLinkHandler
import com.tangem.features.mcp.api.deeplink.McpDeepLinkHandler.Companion.USER_CODE_KEY
import com.tangem.features.walletconnect.connections.components.McpIntentsHistoryComponent
import com.tangem.features.walletconnect.connections.components.McpSessionInfoComponent
import com.tangem.features.walletconnect.connections.components.WcConnectionsComponent
import com.tangem.features.walletconnect.connections.entity.WcConnections
import com.tangem.features.walletconnect.connections.entity.WcConnectionsState
import com.tangem.features.walletconnect.connections.entity.WcConnectionsTopAppBarConfig
import com.tangem.features.walletconnect.connections.model.transformers.WcConnectionsTransformer
import com.tangem.features.walletconnect.connections.routes.WcConnectionsBottomSheetConfig
import com.tangem.features.walletconnect.impl.R
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.transformer.update
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class WcConnectionsModel @Inject constructor(
    private val router: Router,
    private val uiMessageSender: UiMessageSender,
    private val listenToQrScanningUseCase: ListenToQrScanningUseCase,
    private val wcSessionsUseCase: WcSessionsUseCase,
    private val getWalletsUseCase: GetWalletsUseCase,
    private val wcDisconnectUseCase: WcDisconnectUseCase,
    private val multiAccountListSupplier: MultiAccountListSupplier,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val wcPairService: WcPairService,
    private val mcpRequestService: McpRequestService,
    private val mcpRepository: McpRepository,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analytics: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
) : Model(), McpSessionInfoComponent.ModelCallback, McpIntentsHistoryComponent.ModelCallback {

    private val params = paramsContainer.require<WcConnectionsComponent.Params>()
    val uiState: StateFlow<WcConnectionsState>
        field = MutableStateFlow<WcConnectionsState>(getInitialState())
    val bottomSheetNavigation: SlotNavigation<WcConnectionsBottomSheetConfig> = SlotNavigation()

    private val selectedWalletId = MutableStateFlow<String?>(value = params.userWalletId.stringValue)

    /** The owner's retry, which keeps the failed section in place and spins its button while it runs. */
    private val isAgentsReloading = MutableStateFlow(value = false)

    /** The repository keeps the list hot, so the screen only has to collect it. */
    private val mcpSessions: Flow<McpSessionsLce> = mcpRepository.getSessions()

    init {
        analytics.send(ConnectionsAnalyticEvents.ScreenOpened())
        listenQrUpdates()
        listenWcSessions()
    }

    private fun listenQrUpdates() {
        listenToQrScanningUseCase.listen(SourceType.WALLET_CONNECT)
            .getOrElse { emptyFlow() }
            .onEach { result ->
                val mcpUserCode = parseMcpUserCode(result.qrCode)
                if (mcpUserCode != null) {
                    mcpRequestService.request(McpRequest.Pair(userCode = mcpUserCode))
                    return@onEach
                }
                val source = when (result.resultSource) {
                    QrResultSource.CLIPBOARD -> WcPairRequest.Source.CLIPBOARD
                    QrResultSource.CAMERA,
                    QrResultSource.GALLERY,
                    -> WcPairRequest.Source.QR
                }
                wcPairService.pair(
                    WcPairRequest(
                        userWalletId = getPairingWalletId(),
                        uri = result.qrCode,
                        source = source,
                        screen = WcPairRequest.Screen.WALLET_CONNECT,
                    ),
                )
            }
            .launchIn(modelScope)
    }

    /**
     * A dApp is paired with the wallet whose tab is open, so it shows up where it was connected from. The wallet
     * the screen was opened for is only a fallback for a scan that lands before the tabs are built.
     */
    private fun getPairingWalletId(): UserWalletId {
        val content = uiState.value.connections as? WcConnections.Content ?: return params.userWalletId
        return UserWalletId(content.selectedWalletId)
    }

    /**
     * The screen lists connected MCP agents next to the dApp sessions, so its scanner accepts an MCP pairing link
     * too — anything else stays on the WalletConnect path.
     */
    private fun parseMcpUserCode(qrCode: String): String? {
        val uri = runCatching { Uri.parse(qrCode) }.getOrNull() ?: return null
        if (!McpDeepLinkHandler.canHandle(uri)) return null

        return runCatching { uri.getQueryParameter(USER_CODE_KEY) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun listenWcSessions() {
        combine(
            flow = combine(getWalletsUseCase(), wcSessionsUseCase.invoke().distinctUntilChanged(), ::Pair),
            flow2 = isAccountsModeEnabledUseCase(),
            flow3 = multiAccountListSupplier(Unit),
            flow4 = combine(mcpSessions, isAgentsReloading, ::Pair),
            flow5 = selectedWalletId,
            transform = { (wallets, sessionsMap), isAccountMode, accountLists, agents, selectedWalletId ->
                val (agentSessions, isAgentsReloading) = agents

                uiState.update(
                    WcConnectionsTransformer(
                        wallets = wallets,
                        sessionsMap = sessionsMap,
                        accountLists = accountLists,
                        mcpSessions = agentSessions,
                        isAgentsReloading = isAgentsReloading,
                        isAccountMode = isAccountMode,
                        selectedWalletId = selectedWalletId,
                        onWalletSelect = { walletId -> this.selectedWalletId.value = walletId },
                        onAgentsReloadClick = ::reloadAgents,
                        openAppInfoModal = ::openAppInfoModal,
                        openMcpSessionModal = ::openMcpSessionModal,
                    ),
                )
            },
        )
            .launchIn(modelScope)
    }

    /** Guarded by [isAgentsReloading] so a second tap doesn't start a read while the first is running. */
    private fun reloadAgents() {
        if (isAgentsReloading.value) return

        modelScope.launch {
            isAgentsReloading.value = true
            mcpRepository.reloadSessions()
            isAgentsReloading.value = false
        }
    }

    private fun openMcpSessionModal(session: McpSession, walletName: String) {
        bottomSheetNavigation.activate(
            WcConnectionsBottomSheetConfig.McpSession(sessionId = session.id, walletName = walletName),
        )
    }

    override fun onOpenIntentsHistory(session: McpSession) {
        bottomSheetNavigation.activate(
            WcConnectionsBottomSheetConfig.McpIntentsHistory(
                sessionId = session.id,
                walletId = session.walletId,
                agentName = session.clientName ?: session.clientOrigin ?: session.clientId,
                analyticsAgentName = session.analyticsAgentName(),
                connectedAtMillis = session.createdAtMillis,
            ),
        )
    }

    override fun onIntentsHistoryDismiss() {
        bottomSheetNavigation.dismiss()
    }

    private fun openAppInfoModal(session: WcSession) {
        bottomSheetNavigation.activate(WcConnectionsBottomSheetConfig.ConnectedApp(session.sdkModel.topic))
    }

    private fun openQrScanScreen() {
        router.push(QrScanningFeatureEntry(source = QrScanningFeatureEntry.Source.WalletConnect))
    }

    private fun showDisconnectAllDialog() {
        val message = DialogMessage(
            title = resourceReference(R.string.wc_disconnect_all_alert_title),
            message = resourceReference(R.string.wc_disconnect_all_alert_desc),
            firstActionBuilder = {
                EventMessageAction(
                    title = resourceReference(R.string.common_disconnect),
                    onClick = ::disconnectAllSessions,
                )
            },
            secondActionBuilder = { cancelAction() },
        )
        uiMessageSender.send(message)
    }

    private fun disconnectAllSessions() {
        analytics.send(ConnectionsAnalyticEvents.ButtonDisconnectAll())
        modelScope.launch {
            coroutineScope {
                launch { mcpRepository.revokeAllSessions() }
                launch { wcDisconnectUseCase.disconnectAll() }
            }

            uiMessageSender.send(SnackbarMessage(message = resourceReference(R.string.wc_all_dapps_disconnected)))
        }
    }

    private fun getInitialState(): WcConnectionsState {
        return WcConnectionsState(
            topAppBarConfig = WcConnectionsTopAppBarConfig(
                startButtonUM = TopAppBarButtonUM.Back(
                    onBackClicked = router::pop,
                    enabled = true,
                ),
                disconnectAllItem = TangemDropdownMenuItem(
                    title = resourceReference(R.string.wc_disconnect_all),
                    textColor = themedColor { TangemTheme.colors3.text.accent.red },
                    onClick = ::showDisconnectAllDialog,
                ),
            ),
            connections = WcConnections.Loading,
            onNewConnectionClick = ::openQrScanScreen,
        )
    }
}