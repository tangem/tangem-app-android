package com.tangem.features.mcp.impl.pair.model

import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.pushNew
import com.arkivanov.decompose.router.stack.replaceAll
import com.tangem.common.ui.account.PortfolioSelectUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.notifications.SystemNotificationsStateProvider
import com.tangem.core.navigation.settings.SettingsManager
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.domain.mcp.models.McpDeviceVerification
import com.tangem.domain.mcp.models.analytics.McpAuthorizationAnalyticsEvent
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.mcp.models.McpWalletNotLinkedException
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.EnableAddressesSharingUseCase
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.mcp.api.analytics.McpAnalyticsErrorCode
import com.tangem.features.mcp.impl.R
import com.tangem.features.mcp.impl.pair.McpPairComponent
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The service answered the approval without an error, but did not grant the access. */
private const val REFUSED_ERROR_CODE = "refused"

@Suppress("LongParameterList")
@ModelScoped
internal class McpPairModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val appScope: AppCoroutineScope,
    private val router: Router,
    private val systemNotificationsStateProvider: SystemNotificationsStateProvider,
    private val settingsManager: SettingsManager,
    private val mcpRepository: McpRepository,
    private val enableAddressesSharingUseCase: EnableAddressesSharingUseCase,
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase,
    private val walletLinkGate: McpWalletLinkGate,
    private val walletsRepository: WalletsRepository,
    private val messageSender: UiMessageSender,
    private val analytics: AnalyticsEventHandler,
    val selectorController: PortfolioSelectorController,
    portfolioFetcherFactory: PortfolioFetcher.Factory,
    paramsContainer: ParamsContainer,
) : Model() {

    private val params = paramsContainer.require<McpPairComponent.Params>()

    val stackNavigation = StackNavigation<McpPairRoutes>()

    val portfolioFetcher: PortfolioFetcher = portfolioFetcherFactory.create(
        mode = PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true),
        scope = modelScope,
    ).let { fetcher ->
        if (walletLinkGate.isEnabled) LinkableWalletsPortfolioFetcher(fetcher, walletLinkGate::canBeLinked) else fetcher
    }

    private val connectState = MutableStateFlow(ConnectState())
    private val verification = MutableStateFlow<McpDeviceVerification?>(value = null)

    private val notificationsWarning = McpNotificationsWarningUM(
        onOpenSettingsClick = settingsManager::openAppNotificationSettings,
    )

    private val requestPushPermissionChannel = Channel<Unit>(Channel.BUFFERED)

    private val pendingConnect = PendingConnectTracker()

    /** One-shot requests to launch the system push permission prompt, consumed by the component. */
    val requestPushPermission: Flow<Unit> = requestPushPermissionChannel.receiveAsFlow()

    val uiState: StateFlow<McpPairUM>
        field = MutableStateFlow<McpPairUM>(McpPairUM.Loading)

    init {
        analytics.send(McpAuthorizationAnalyticsEvent.ConnectionReceived())
        modelScope.launch {
            if (selectInitialWallet()) {
                observeSelectedWallet()
                if (walletLinkGate.isEnabled) closeSelectorOnSelection()
            }
        }
        loadVerification()
    }

    private fun loadVerification() {
        modelScope.launch {
            mcpRepository.getDeviceVerification(userCode = params.request.userCode)
                .fold(
                    ifLeft = { error -> onPairFailed(McpAnalyticsErrorCode.of(error)) },
                    ifRight = { loaded ->
                        verification.value = loaded
                        analytics.send(McpAuthorizationAnalyticsEvent.AgentConnectionRequested(loaded))
                    },
                )
        }
    }

    fun onResume() {
        // The user may have come back from the system settings with notifications turned on.
        if (!connectState.value.isPushDenied) return
        if (systemNotificationsStateProvider.areNotificationsEnabled()) {
            connectState.update { it.copy(isPushDenied = false) }
        }
    }

    fun onPushPermissionResult() {
        val walletId = if (walletLinkGate.isEnabled) {
            pendingConnect.walletAwaitingPushPermission() ?: return
        } else {
            selectorController.selectedAccountSync?.userWalletId
        }
        // The granted flag alone is unreliable: an already-granted-but-OS-disabled app returns true
        // instantly, and pre-Android 13 there is no runtime permission at all.
        if (systemNotificationsStateProvider.areNotificationsEnabled()) {
            connectState.update { it.copy(isPushDenied = false) }
            walletId?.let { pair(it) }
        } else {
            pendingConnect.clear()
            connectState.value = ConnectState(isConnecting = false, isPushDenied = true)
            analytics.send(McpAuthorizationAnalyticsEvent.NoticePushPermissionRequired())
        }
    }

    fun onDecline() = onClose()

    fun onClose() {
        rejectVerification()
        router.pop()
    }

    /**
     * Dismissing the sheet turns the request down, exactly like Decline: left alone the user code
     * stays valid until its TTL, so the same deep link would open the confirmation all over again.
     *
     * Sent on [appScope] and not awaited — the sheet is already gone, a model-bound scope would
     * cancel the request halfway, and a failure has no screen left to be reported on.
     */
    private fun rejectVerification() {
        if (connectState.value.isConnected) return
        val verification = verification.value ?: return

        analytics.send(McpAuthorizationAnalyticsEvent.ButtonDecline(verification))
        appScope.launch { mcpRepository.rejectDeviceVerification(verification) }
    }

    private fun onConnect(wallet: UserWallet) {
        if (walletLinkGate.isEnabled) onConnectWithLinking(wallet) else onConnectLegacy(wallet)
    }

    @RemoveWithToggle("AND_19455_MCP_WALLET_LINKING_ENABLED")
    private fun onConnectLegacy(wallet: UserWallet) {
        connectState.update { it.copy(isConnecting = true) }
        verification.value?.let { analytics.send(McpAuthorizationAnalyticsEvent.ButtonApprove(it)) }
        modelScope.launch {
            when {
                !walletsRepository.isWalletRegistered(wallet.walletId) -> {
                    connectState.update { it.copy(isConnecting = false) }
                    showWalletNeedsSyncAlert()
                }
                systemNotificationsStateProvider.areNotificationsEnabled() -> pair(wallet.walletId)
                else -> requestPushPermissionChannel.trySend(Unit)
            }
        }
    }

    @RemoveWithToggle("AND_19455_MCP_WALLET_LINKING_ENABLED")
    private fun showWalletNeedsSyncAlert() = messageSender.send(walletNeedsSyncDialog())

    private fun onConnectWithLinking(wallet: UserWallet) {
        if (connectState.value.isConnecting || connectState.value.isConnected) return
        pendingConnect.startLinking(wallet.walletId)
        connectState.update { it.copy(isConnecting = true) }
        verification.value?.let { analytics.send(McpAuthorizationAnalyticsEvent.ButtonApprove(it)) }
        modelScope.launch {
            if (linkWallet(wallet)) {
                continueConnect(wallet.walletId)
            } else {
                finishConnect()
            }
        }
    }

    private suspend fun linkWallet(wallet: UserWallet): Boolean {
        val result = walletLinkGate.ensureLinked(wallet)
        if (result == McpLinkResult.TryLater) {
            messageSender.send(retryLaterDialog())
        }
        return result == McpLinkResult.Linked
    }

    private fun continueConnect(walletId: UserWalletId) {
        if (systemNotificationsStateProvider.areNotificationsEnabled()) {
            pair(walletId)
        } else {
            pendingConnect.startAwaitingPushPermission(walletId)
            requestPushPermissionChannel.trySend(Unit)
        }
    }

    private fun finishConnect() {
        pendingConnect.clear()
        connectState.update { it.copy(isConnecting = false) }
    }

    /** The client and the scope are never chosen here, they are echoed back from the verification. */
    private fun pair(walletId: UserWalletId, isRelinkAllowed: Boolean = true) {
        val verification = verification.value
        if (verification == null) {
            onPairFailed(McpAnalyticsErrorCode.UNKNOWN)
            return
        }

        modelScope.launch {
            mcpRepository.approveDeviceVerification(verification = verification, walletId = walletId)
                .fold(
                    ifLeft = { error ->
                        if (error is McpWalletNotLinkedException && walletLinkGate.isEnabled && isRelinkAllowed) {
                            relinkAndPair(walletId)
                        } else {
                            onPairFailed(McpAnalyticsErrorCode.of(error))
                        }
                    },
                    ifRight = { result ->
                        if (result.isSuccess) {
                            onPaired(verification, walletId)
                        } else {
                            onPairFailed(REFUSED_ERROR_CODE)
                        }
                    },
                )
        }
    }

    /**
     * The local mark said the wallet is linked, but the backend does not know it: the mark is dropped, the wallet is
     * linked again and the same approval is retried once.
     */
    private suspend fun relinkAndPair(walletId: UserWalletId) {
        val wallet = portfolioFetcher.data.first().balances[walletId]?.userWallet
        if (wallet == null) {
            onPairFailed(McpAnalyticsErrorCode.UNKNOWN)
            return
        }
        pendingConnect.startLinking(walletId)
        when (walletLinkGate.relink(wallet)) {
            McpLinkResult.Linked -> pair(walletId = walletId, isRelinkAllowed = false)
            McpLinkResult.TryLater -> {
                messageSender.send(retryLaterDialog())
                finishConnect()
            }
            McpLinkResult.Dismissed, McpLinkResult.NotSupported -> finishConnect()
        }
    }

    private fun onPaired(verification: McpDeviceVerification, walletId: UserWalletId) {
        analytics.send(McpAuthorizationAnalyticsEvent.AgentConnected(verification))
        shareAddresses(walletId)
        pendingConnect.clear()
        connectState.update { it.copy(isConnecting = false, isConnected = true) }
        // Replaces instead of pushing: there is nothing to go back to once the agent is connected.
        stackNavigation.replaceAll(McpPairRoutes.Success)
    }

    /**
     * The agent reads the portfolio by the wallet's addresses, so they are pushed as soon as it is authorized.
     *
     * Sent on [appScope]: the success screen is shown right away and the user may close the sheet before the
     * push completes. A failure is retried by the saver itself, and every later token push carries the
     * addresses anyway, so there is nothing to report here.
     */
    private fun shareAddresses(walletId: UserWalletId) {
        appScope.launch { enableAddressesSharingUseCase(walletId) }
    }

    /**
     * Every failure of the flow reads the same to the user, so there is nothing to branch on: the
     * server answers an unknown, expired and already used code alike, and neither end of the pairing
     * can be resumed in place. The sheet goes away and the alert carries the reason.
     */
    private fun onPairFailed(errorCode: String) {
        analytics.send(McpAuthorizationAnalyticsEvent.AuthorizationFailed(errorCode))
        finishConnect()
        messageSender.send(retryLaterDialog())
        router.pop()
    }

    private suspend fun selectInitialWallet(): Boolean {
        val selectedWallet = getSelectedWalletSyncUseCase().getOrNull()
        val balances = portfolioFetcher.data.first().balances
        val portfolio = selectedWallet?.let { balances[it.walletId] }
            ?: balances.values.firstOrNull()
        val accountId = portfolio?.accountsBalance?.mainAccount?.accountId
        if (accountId == null) {
            if (walletLinkGate.isEnabled) messageSender.send(noCompatibleWalletDialog())
            router.pop()
            return false
        }
        if (selectorController.selectedAccountSync == null) selectorController.selectAccount(accountId)
        return true
    }

    private fun observeSelectedWallet() {
        combine(
            flow = portfolioFetcher.data,
            flow2 = selectedWalletWithData(),
            flow3 = connectState,
            flow4 = verification,
            transform = ::createState,
        )
            .onEach { state -> uiState.value = state }
            .launchIn(modelScope)
    }

    private fun selectedWalletWithData(): Flow<Pair<UserWallet, AccountStatus.CryptoPortfolio>> {
        return if (walletLinkGate.isEnabled) {
            selectorController.selectedAccountWithData(portfolioFetcher).filterNotNull()
        } else {
            selectedWalletWithDataLegacy()
        }
    }

    @RemoveWithToggle("AND_19455_MCP_WALLET_LINKING_ENABLED")
    private fun selectedWalletWithDataLegacy(): Flow<Pair<UserWallet, AccountStatus.CryptoPortfolio>> {
        return selectorController.selectedAccount
            .filterNotNull()
            .runningReduce { _, new ->
                val isWalletRegistered = walletsRepository.isWalletRegistered(new.userWalletId)
                if (!isWalletRegistered) {
                    showWalletNeedsSyncAlert()
                } else {
                    stackNavigation.pop()
                }
                new
            }
            .flatMapLatest { selectorController.selectedAccountWithData(portfolioFetcher) }
            .filterNotNull()
    }

    private fun closeSelectorOnSelection() {
        selectorController.selectedAccount.filterNotNull().drop(1)
            .onEach { stackNavigation.pop() }
            .launchIn(modelScope)
    }

    private fun createState(
        portfolios: PortfolioFetcher.Data,
        selected: Pair<UserWallet, AccountStatus.CryptoPortfolio>,
        connect: ConnectState,
        verification: McpDeviceVerification?,
    ): McpPairUM {
        verification ?: return McpPairUM.Loading
        val agent = createAgent(verification)
        if (connect.isConnected) return McpPairUM.Success(agentName = agent.name, onDone = ::onClose)

        val wallet = selected.first
        return McpPairUM.AgentInfo(
            agent = agent,
            wallet = PortfolioSelectUM(
                icon = null,
                name = stringReference(wallet.name),
                isAccountMode = false,
                isMultiChoice = portfolios.balances.size > 1,
                onClick = {
                    if (!walletLinkGate.isEnabled || !connectState.value.isConnecting) {
                        stackNavigation.pushNew(McpPairRoutes.PortfolioSelector)
                    }
                },
            ),
            notificationsWarning = if (connect.isPushDenied) notificationsWarning else null,
            connectButton = McpConnectButtonUM(
                // The agent asks for every transaction approval through a push, so a connection
                // established without notifications would be unusable.
                isEnabled = !connect.isPushDenied,
                isLoading = connect.isConnecting,
                onClick = { onConnect(wallet) },
            ),
            onDecline = ::onDecline,
        )
    }

    private data class ConnectState(
        val isConnecting: Boolean = false,
        val isPushDenied: Boolean = false,
        val isConnected: Boolean = false,
    )
}

private fun retryLaterDialog() = DialogMessage(
    title = resourceReference(R.string.common_something_went_wrong),
    message = resourceReference(R.string.common_try_again_later),
)

private fun noCompatibleWalletDialog() = DialogMessage(
    title = resourceReference(R.string.mcp_connection_request_no_compatible_wallet_title),
    message = resourceReference(R.string.mcp_connection_request_no_compatible_wallet_description),
)

private fun createAgent(verification: McpDeviceVerification): McpAgentUM {
    val clientName = verification.clientName
    return if (clientName != null) {
        McpAgentUM(
            name = stringReference(clientName),
            origin = verification.clientOrigin?.let(::stringReference),
            iconUrl = verification.clientIconUrl,
        )
    } else {
        McpAgentUM(
            name = stringReference(verification.clientOrigin ?: verification.userCode),
            origin = null,
            iconUrl = verification.clientIconUrl,
        )
    }
}

@RemoveWithToggle("AND_19455_MCP_WALLET_LINKING_ENABLED")
private fun walletNeedsSyncDialog() = DialogMessage(
    title = resourceReference(R.string.mcp_connection_request_wallet_needs_sync_title),
    message = resourceReference(R.string.mcp_connection_request_wallet_needs_sync_description),
    firstActionBuilder = {
        EventMessageAction(
            title = resourceReference(R.string.common_got_it),
            onClick = onDismissRequest,
        )
    },
)