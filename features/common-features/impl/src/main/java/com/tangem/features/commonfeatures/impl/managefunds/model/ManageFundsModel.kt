package com.tangem.features.commonfeatures.impl.managefunds.model

import androidx.compose.runtime.Immutable
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.tangem.blockchainsdk.compatibility.getTokenIdIfL2Network
import com.tangem.common.ui.markets.action.CryptoCurrencyData
import com.tangem.common.ui.markets.action.TokenActionsBSContentUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.account.status.usecase.GetCryptoCurrencyActionsUseCaseV2
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.jointaccount.model.JointOperationSlot
import com.tangem.domain.jointaccount.usecase.GetJointOperationSlotUseCase
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.isMainAccount
import com.tangem.domain.models.account.derivationIndex
import com.tangem.domain.models.account.filterCryptoPortfolio
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.commonfeatures.api.managefunds.ManageFundsComponent
import com.tangem.features.commonfeatures.api.addtoportfolio.AvailableToAddData
import com.tangem.features.commonfeatures.api.addtoportfolio.AvailableToAddWallet
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenAnalyticsPayload
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenBridge
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenResult
import com.tangem.features.commonfeatures.api.tokenactions.BottomAction
import com.tangem.features.commonfeatures.impl.R
import com.tangem.features.commonfeatures.impl.managefunds.analytics.ManageFundsAnalyticsEvent
import com.tangem.features.commonfeatures.impl.managefunds.analytics.TransferAnalyticsEvent
import com.tangem.features.commonfeatures.impl.tokenactions.TokenActionsComponent
import com.tangem.features.commonfeatures.impl.userportfolio.state.UserPortfolioStateController
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList")
internal class ManageFundsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    chooseTokenBridgeFactory: ChooseTokenBridge.Factory,
    userPortfolioStateControllerFactory: UserPortfolioStateController.Factory,
    private val getCryptoCurrencyActionsUseCase: GetCryptoCurrencyActionsUseCaseV2,
    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier,
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val router: Router,
    private val getJointOperationSlotUseCase: GetJointOperationSlotUseCase,
    private val messageSender: UiMessageSender,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model(), TokenActionsComponent.Callbacks {

    private val params = paramsContainer.require<ManageFundsComponent.Params>()
    val launchMode: ManageFundsComponent.LaunchMode = params.launchMode
    val flowType: ManageFundsComponent.FlowType = params.flowType

    private val routeStack = MutableStateFlow(listOf<UiRoute>(UiRoute.Loading))

    val uiRoute: StateFlow<UiRoute> = routeStack
        .map { it.last() }
        .distinctUntilChanged()
        .stateIn(modelScope, SharingStarted.Eagerly, initialValue = UiRoute.Loading)

    val canGoBack: StateFlow<Boolean> = routeStack
        .map { it.size > 1 }
        .distinctUntilChanged()
        .stateIn(modelScope, SharingStarted.Eagerly, initialValue = false)

    private val tokenActionsTrigger = MutableStateFlow<TokenActionsRequest?>(null)
    private val filteredEntries = MutableStateFlow<List<FilteredEntry>>(emptyList())
    val jointSlotBusyNavigation: SlotNavigation<String> = SlotNavigation()

    val currentBottomAction: MutableStateFlow<BottomAction> =
        MutableStateFlow(BottomAction.None)

    @OptIn(ExperimentalCoroutinesApi::class)
    val tokenActionsData: Flow<CryptoCurrencyData> = tokenActionsTrigger
        .filterNotNull()
        .flatMapLatest { request ->
            combine(
                getCryptoCurrencyActionsUseCase(
                    accountId = request.account.account.accountId,
                    currency = request.status.currency,
                ),
                isAccountsModeEnabledUseCase(),
            ) { actionsState, isAccountMode ->
                CryptoCurrencyData(
                    userWallet = request.userWallet,
                    status = actionsState.cryptoCurrencyStatus,
                    actions = actionsState.states,
                    isAccountMode = isAccountMode,
                    account = request.account,
                )
            }
        }

    val chooseTokenBridge: ChooseTokenBridge by lazy {
        chooseTokenBridgeFactory.create(
            modelScope = modelScope,
            settings = when (flowType) {
                ManageFundsComponent.FlowType.AddFunds -> ChooseTokenBridge.Settings.AddFunds
                ManageFundsComponent.FlowType.Transfer -> ChooseTokenBridge.Settings.Transfer
            },
            analyticsPayload = setOf(ChooseTokenAnalyticsPayload.ScreensSources(SCREEN_SOURCE)),
        )
    }

    val userPortfolioStateController: UserPortfolioStateController = userPortfolioStateControllerFactory.create(
        modelScope = modelScope,
        onTokenSelected = { result ->
            openTokenActions(
                request = TokenActionsRequest(
                    userWallet = result.wallet,
                    account = result.account,
                    status = result.addedCurrency,
                ),
                bottomAction = BottomAction.None,
            )
        },
    )

    init {
        when (val mode = launchMode) {
            is ManageFundsComponent.LaunchMode.ChooseToken -> initChooseToken(mode)
            is ManageFundsComponent.LaunchMode.TokenActionsOnly -> initTokenActionsOnly(mode)
            is ManageFundsComponent.LaunchMode.FilteredByRawId -> initFilteredByRawId(mode)
        }
    }

    fun onBack() {
        routeStack.update { stack -> if (stack.size > 1) stack.dropLast(1) else stack }
    }

    fun onDismiss() = params.onDismiss()

    override fun onBottomActionClick(bottomAction: BottomAction) {
        val request = tokenActionsTrigger.value
        if (bottomAction == BottomAction.GoToToken && request != null) {
            router.push(
                TokenDetailsFeatureEntry(
                    userWalletId = request.userWallet.walletId,
                    currency = request.status.currency,
                ),
            )
        }
        params.onDismiss()
    }

    override fun onQuickActionClick(action: TokenActionsBSContentUM.Action, shouldDismiss: Boolean) {
        val event = when (flowType) {
            ManageFundsComponent.FlowType.AddFunds -> addFundsQuickActionEvent(action)
            ManageFundsComponent.FlowType.Transfer -> when (action) {
                TokenActionsBSContentUM.Action.Send -> TransferAnalyticsEvent.ButtonSend()
                TokenActionsBSContentUM.Action.Exchange -> TransferAnalyticsEvent.ButtonSwap()
                TokenActionsBSContentUM.Action.SendWithSwap -> TransferAnalyticsEvent.ButtonSwapAndSend()
                TokenActionsBSContentUM.Action.Sell -> TransferAnalyticsEvent.ButtonSell()
                else -> null
            }
        }
        event?.let { analyticsEventHandler.send(it) }
        if (shouldDismiss) {
            params.onDismiss()
        }
    }

    private fun addFundsQuickActionEvent(action: TokenActionsBSContentUM.Action): AnalyticsEvent? {
        val request = tokenActionsTrigger.value
        return if (launchMode is ManageFundsComponent.LaunchMode.TokenActionsOnly && request != null) {
            tokenScreenQuickActionEvent(action, request)
        } else {
            when (action) {
                TokenActionsBSContentUM.Action.Buy -> ManageFundsAnalyticsEvent.ButtonBuy()
                TokenActionsBSContentUM.Action.Exchange -> ManageFundsAnalyticsEvent.ButtonSwap()
                TokenActionsBSContentUM.Action.Receive -> ManageFundsAnalyticsEvent.ButtonReceive()
                else -> null
            }
        }
    }

    private fun tokenScreenQuickActionEvent(
        action: TokenActionsBSContentUM.Action,
        request: TokenActionsRequest,
    ): AnalyticsEvent? {
        val token = request.status.currency.symbol
        val blockchain = request.status.currency.network.name
        val derivationIndex = request.account.account
            .takeUnless { it.isMainAccount }
            ?.derivationIndex?.value
        return when (action) {
            TokenActionsBSContentUM.Action.Buy -> TokenScreenAnalyticsEvent.ButtonWithParams.ButtonBuy(
                token = token,
                blockchain = blockchain,
                status = TokenScreenAnalyticsEvent.AVAILABLE,
                derivationIndex = derivationIndex,
            )
            TokenActionsBSContentUM.Action.Exchange -> TokenScreenAnalyticsEvent.ButtonWithParams.ButtonExchange(
                token = token,
                status = TokenScreenAnalyticsEvent.AVAILABLE,
                blockchain = blockchain,
                derivationIndex = derivationIndex,
            )
            TokenActionsBSContentUM.Action.Receive -> TokenScreenAnalyticsEvent.ButtonWithParams.ButtonReceive(
                token = token,
                status = TokenScreenAnalyticsEvent.AVAILABLE,
                blockchain = blockchain,
            )
            else -> null
        }
    }

    fun buildAvailableToAddDataForChooser(): AvailableToAddData {
        val byWallet = filteredEntries.value.groupBy { it.userWallet.walletId }
        return AvailableToAddData(
            availableToAddWallets = byWallet.mapValues { (_, entries) ->
                AvailableToAddWallet(
                    userWallet = entries.first().userWallet,
                    accounts = entries.map { it.account }.distinct(),
                    availableNetworks = emptySet(),
                    availableToAddAccounts = emptyMap(),
                )
            },
        )
    }

    private fun initChooseToken(mode: ManageFundsComponent.LaunchMode.ChooseToken) {
        chooseTokenBridge.selectWalletTab(mode.userWalletId)
        sendMethodScreenOpenedEvent()
        replaceRoot(UiRoute.ChooseToken)
        modelScope.launch {
            chooseTokenBridge.onCurrencyChosen.receiveAsFlow().collect(::openTokenActionsFromBridge)
        }
        modelScope.launch {
            chooseTokenBridge.onClose.receiveAsFlow().collect { params.onDismiss() }
        }
    }

    private fun initTokenActionsOnly(mode: ManageFundsComponent.LaunchMode.TokenActionsOnly) {
        modelScope.launch {
            val wallet = getUserWalletUseCase.invokeFlow(mode.userWalletId)
                .mapNotNull { it.getOrNull() }
                .first()
            val match = multiAccountStatusListSupplier()
                .first()
                .firstOrNull { it.userWalletId == mode.userWalletId }
                ?.accountStatuses
                ?.filterIsInstance<AccountStatus.CryptoPortfolio>()
                ?.firstNotNullOfOrNull { accountStatus ->
                    accountStatus.tokenList.flattenCurrencies()
                        .firstOrNull { it.currency.id == mode.currency.id }
                        ?.let { accountStatus to it }
                }
                ?: run {
                    params.onDismiss()
                    return@launch
                }
            sendMethodScreenOpenedEvent()
            tokenActionsTrigger.value = TokenActionsRequest(wallet, match.first, match.second)
            replaceRoot(tokenActionsRoute(match.second))
        }
    }

    private fun initFilteredByRawId(mode: ManageFundsComponent.LaunchMode.FilteredByRawId) {
        modelScope.launch {
            val entries = collectFilteredEntries(mode.rawCurrencyId)
            if (entries.isNotEmpty()) {
                sendMethodScreenOpenedEvent()
            }
            when (entries.size) {
                0 -> params.onDismiss()
                1 -> {
                    val entry = entries.first()
                    tokenActionsTrigger.value = TokenActionsRequest(entry.userWallet, entry.account, entry.status)
                    replaceRoot(tokenActionsRoute(entry.status))
                }
                else -> {
                    filteredEntries.value = entries
                    replaceRoot(UiRoute.UserPortfolio)
                }
            }
        }
    }

    private suspend fun collectFilteredEntries(rawCurrencyId: CryptoCurrency.RawID): List<FilteredEntry> {
        val accountLists = multiAccountStatusListSupplier().first()
        return accountLists.flatMap { accountStatusList ->
            val wallet = getUserWalletUseCase.invokeFlow(accountStatusList.userWalletId)
                .mapNotNull { it.getOrNull() }
                .firstOrNull()
                ?: return@flatMap emptyList()
            accountStatusList.accountStatuses.filterCryptoPortfolio().flatMap { accountStatus ->
                accountStatus.tokenList.flattenCurrencies()
                    .filter { status ->
                        val id = status.currency.id.rawCurrencyId ?: return@filter false
                        getTokenIdIfL2Network(id.value) == rawCurrencyId.value
                    }
                    .map { status -> FilteredEntry(wallet, accountStatus, status) }
            }
        }
    }

    private fun sendMethodScreenOpenedEvent() {
        val source = when (launchMode) {
            is ManageFundsComponent.LaunchMode.ChooseToken -> AnalyticsParam.ScreensSources.Main
            is ManageFundsComponent.LaunchMode.TokenActionsOnly -> AnalyticsParam.ScreensSources.Token
            is ManageFundsComponent.LaunchMode.FilteredByRawId -> AnalyticsParam.ScreensSources.Market
        }
        val event = when (flowType) {
            ManageFundsComponent.FlowType.AddFunds -> ManageFundsAnalyticsEvent.MethodScreenOpened(source = source)
            ManageFundsComponent.FlowType.Transfer -> TransferAnalyticsEvent.MethodScreenOpened(source = source)
        }
        analyticsEventHandler.send(event)
    }

    private suspend fun openTokenActionsFromBridge(result: ChooseTokenResult) {
        val account = result.account as? AccountStatus.CryptoPortfolio ?: return
        if (isTransferBlocked(account = account, currency = result.currency.currency)) return
        openTokenActions(
            request = TokenActionsRequest(result.wallet, account, result.currency),
            bottomAction = if (result.wasJustAdded) {
                BottomAction.GoToToken
            } else {
                BottomAction.None
            },
        )
    }

    private suspend fun isTransferBlocked(account: AccountStatus.CryptoPortfolio, currency: CryptoCurrency): Boolean {
        if (flowType != ManageFundsComponent.FlowType.Transfer) return false
        val jointAccount = (account as? AccountStatus.Joint)?.account ?: return false

        when (getJointOperationSlotUseCase(account = jointAccount, network = currency.network)) {
            JointOperationSlot.FREE -> return false
            JointOperationSlot.BUSY -> jointSlotBusyNavigation.activate(currency.network.name)
            JointOperationSlot.UNKNOWN -> messageSender.send(
                SnackbarMessage(resourceReference(R.string.common_unknown_error)),
            )
        }
        return true
    }

    private fun openTokenActions(request: TokenActionsRequest, bottomAction: BottomAction) {
        tokenActionsTrigger.value = request
        currentBottomAction.value = bottomAction
        pushRoute(tokenActionsRoute(request.status))
    }

    private fun tokenActionsRoute(status: CryptoCurrencyStatus): UiRoute.TokenActions {
        val title = when (flowType) {
            ManageFundsComponent.FlowType.Transfer -> resourceReference(R.string.common_transfer)
            ManageFundsComponent.FlowType.AddFunds ->
                resourceReference(R.string.get_token_title, wrappedList(status.currency.name))
        }
        return UiRoute.TokenActions(title = title)
    }

    private fun replaceRoot(route: UiRoute) {
        routeStack.value = listOf(route)
    }

    private fun pushRoute(route: UiRoute) {
        routeStack.update { it + route }
    }

    @Immutable
    sealed interface UiRoute {
        data object Loading : UiRoute
        data object ChooseToken : UiRoute
        data object UserPortfolio : UiRoute
        data class TokenActions(val title: TextReference) : UiRoute
    }

    private data class TokenActionsRequest(
        val userWallet: UserWallet,
        val account: AccountStatus.CryptoPortfolio,
        val status: CryptoCurrencyStatus,
    )

    private data class FilteredEntry(
        val userWallet: UserWallet,
        val account: AccountStatus.CryptoPortfolio,
        val status: CryptoCurrencyStatus,
    )

    private companion object {
        const val SCREEN_SOURCE = "AddFunds"
    }
}