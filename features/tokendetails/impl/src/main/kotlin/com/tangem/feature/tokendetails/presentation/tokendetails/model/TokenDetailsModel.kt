package com.tangem.feature.tokendetails.presentation.tokendetails.model

import androidx.compose.runtime.Stable
import arrow.core.getOrElse
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.blockchain.common.address.AddressType
import com.tangem.common.routing.AppRoute
import com.tangem.common.routing.deeplink.MarketingDeeplink
import com.tangem.common.routing.deeplink.resolveMarketingDeeplink
import com.tangem.common.ui.bottomsheet.receive.AddressModel
import com.tangem.common.ui.bottomsheet.receive.mapToAddressModels
import com.tangem.common.ui.tokens.getUnavailabilityReasonText
import com.tangem.common.ui.tokens.getUnavailabilityReasonTitle
import com.tangem.common.ui.userwallet.converter.WalletIconUMConverter
import com.tangem.common.ui.userwallet.ext.walletInterationIcon
import com.tangem.common.ui.backup.BackupErrorWarningSender
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.event.JointAccountFakedoorAnalyticsEvent
import com.tangem.core.analytics.models.event.OfframpAnalyticsEvent
import com.tangem.core.analytics.models.event.TransferAnalyticsEvent
import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.core.ui.ds2.toast.TangemToast
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.haptic.VibratorHapticManager
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.core.ui.message.TangemToastMessage
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.account.status.usecase.IsCryptoCurrencyCouldHideUseCase
import com.tangem.domain.account.status.usecase.ManageCryptoCurrenciesUseCase
import com.tangem.domain.account.status.utils.CryptoCurrencyBalanceFetcher
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.dynamicaddresses.DynamicAddressesSupportedBlockchains
import com.tangem.domain.dynamicaddresses.IsDynamicAddressesAvailableUseCase
import com.tangem.domain.dynamicaddresses.IsXpubSupportedUseCase
import com.tangem.domain.dynamicaddresses.repository.DynamicAddressesRepository
import com.tangem.domain.marketing.models.MarketingScreen
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TokenReceiveNotification
import com.tangem.domain.jointaccount.model.JointOperationSlot
import com.tangem.domain.jointaccount.usecase.GetJointOperationSlotUseCase
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.balance.accruingContributions
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.offramp.GetOfframpUrlUseCase
import com.tangem.domain.onramp.CheckOnrampAvailabilityUseCase
import com.tangem.domain.onramp.OnrampGetDefaultCurrencyUseCase
import com.tangem.domain.onramp.model.OnrampSource
import com.tangem.domain.staking.FetchStakingOptionsUseCase
import com.tangem.domain.staking.GetStakingAvailabilityUseCase
import com.tangem.domain.staking.GetStakingEntryInfoUseCase
import com.tangem.domain.staking.model.StakingAvailability
import com.tangem.domain.staking.model.optionOrNull
import com.tangem.domain.tokens.GetCryptoCurrencyActionsUseCase
import com.tangem.domain.tokens.NeedShowYieldSupplyDepositedWarningUseCase
import com.tangem.domain.tokens.SaveViewedTokenReceiveWarningUseCase
import com.tangem.domain.tokens.SaveViewedYieldSupplyWarningUseCase
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.tokens.model.TokenActionsState
import com.tangem.domain.tokens.model.analytics.TokenReceiveCopyActionSource
import com.tangem.domain.tokens.model.analytics.TokenReceiveNewAnalyticsEvent
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent.Companion.toReasonAnalyticsText
import com.tangem.domain.tokens.model.analytics.TokenScreenAnalyticsEvent.DetailsScreenOpened.TokenBalance
import com.tangem.domain.tokens.model.details.NavigationAction
import com.tangem.domain.tokens.model.details.TokenAction
import com.tangem.domain.tokens.model.warnings.CryptoCurrencyWarning
import com.tangem.domain.transaction.error.AssociateAssetError
import com.tangem.domain.transaction.error.IncompleteTransactionError
import com.tangem.domain.transaction.error.OpenTrustlineError
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.usecase.*
import com.tangem.domain.txhistory.usecase.GetExplorerTransactionUrlUseCase
import com.tangem.domain.txhistory.usecase.GetFixedTxHistoryItemsUseCase
import com.tangem.domain.wallets.usecase.*
import com.tangem.domain.yield.supply.models.YieldSupplyRewardBalance
import com.tangem.domain.yield.supply.usecase.GetAccruingBalanceUseCase
import com.tangem.domain.yield.supply.usecase.YieldSupplyGetRewardsBalanceUseCase
import com.tangem.feature.tokendetails.domain.GetCurrencyWarningsUseCase
import com.tangem.feature.tokendetails.presentation.router.InnerTokenDetailsRouter
import com.tangem.feature.tokendetails.presentation.tokendetails.analytics.TokenDetailsCurrencyStatusAnalyticsSender
import com.tangem.feature.tokendetails.presentation.tokendetails.analytics.TokenDetailsNotificationsAnalyticsSender
import com.tangem.feature.tokendetails.presentation.tokendetails.route.TokenDetailsBottomSheetConfig
import com.tangem.feature.tokendetails.presentation.tokendetails.state.*
import com.tangem.feature.tokendetails.presentation.tokendetails.state.factory.QuickTopUpBlockFactory
import com.tangem.feature.tokendetails.presentation.tokendetails.state.factory.TokenDetailsStateFactory
import com.tangem.feature.tokendetails.presentation.tokendetails.state.transformer.*
import com.tangem.features.earn.api.overview.EarnOverviewSupplier
import com.tangem.features.marketing.api.MarketingBannerRequest
import com.tangem.features.rating.RatingComponent
import com.tangem.features.tokendetails.ExpressTransactionsEvent
import com.tangem.features.tokendetails.ExpressTransactionsEventListener
import com.tangem.features.tokendetails.TokenDetailsComponent
import com.tangem.features.tokendetails.impl.R
import com.tangem.features.tokenreceive.TokenReceiveFeatureToggles
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.features.yield.supply.api.YieldSupplyDepositedWarningComponent
import com.tangem.features.yield.supply.api.analytics.YieldSupplyAnalytics
import com.tangem.utils.Provider
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.combine6
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.extensions.isZero
import com.tangem.utils.logging.TangemLogger
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.onEmpty
import java.math.BigDecimal
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass", "TooManyFunctions", "PropertyUsedBeforeDeclaration")
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Stable
@ModelScoped
internal class TokenDetailsModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val cryptoCurrencyBalanceFetcher: CryptoCurrencyBalanceFetcher,
    private val getExploreUrlUseCase: GetExploreUrlUseCase,
    private val getCryptoCurrencyActionsUseCase: GetCryptoCurrencyActionsUseCase,
    private val isCryptoCurrencyCouldHideUseCase: IsCryptoCurrencyCouldHideUseCase,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    private val getCurrencyWarningsUseCase: GetCurrencyWarningsUseCase,
    private val getExplorerTransactionUrlUseCase: GetExplorerTransactionUrlUseCase,
    private val getExtendedPublicKeyForCurrencyUseCase: GetExtendedPublicKeyForCurrencyUseCase,
    private val getStakingEntryInfoUseCase: GetStakingEntryInfoUseCase,
    private val getStakingAvailabilityUseCase: GetStakingAvailabilityUseCase,
    private val fetchStakingOptionsUseCase: FetchStakingOptionsUseCase,
    private val networkHasDerivationUseCase: NetworkHasDerivationUseCase,
    private val isDemoCardUseCase: IsDemoCardUseCase,
    private val backupErrorWarningSender: BackupErrorWarningSender,
    private val associateAssetUseCase: AssociateAssetUseCase,
    private val retryIncompleteTransactionUseCase: RetryIncompleteTransactionUseCase,
    private val openTrustlineUseCase: OpenTrustlineUseCase,
    private val dismissIncompleteTransactionUseCase: DismissIncompleteTransactionUseCase,
    private val getOfframpUrlUseCase: GetOfframpUrlUseCase,
    private val urlOpener: UrlOpener,
    private val analyticsEventsHandler: AnalyticsEventHandler,
    private val vibratorHapticManager: VibratorHapticManager,
    private val clipboardManager: ClipboardManager,
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter,
    private val expressTransactionsEventListener: ExpressTransactionsEventListener,
    paramsContainer: ParamsContainer,
    getUserWalletUseCase: GetUserWalletUseCase,
    private val router: Router,
    private val tokenDetailsRouter: InnerTokenDetailsRouter,
    private val receiveAddressesFactory: ReceiveAddressesFactory,
    private val saveViewedYieldSupplyWarningUseCase: SaveViewedYieldSupplyWarningUseCase,
    private val saveViewedTokenReceiveWarningUseCase: SaveViewedTokenReceiveWarningUseCase,
    private val needShowYieldSupplyDepositedWarningUseCase: NeedShowYieldSupplyDepositedWarningUseCase,
    private val getJointOperationSlotUseCase: GetJointOperationSlotUseCase,
    private val getAccountCryptoCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
    private val manageCryptoCurrenciesUseCase: ManageCryptoCurrenciesUseCase,
    private val yieldSupplyGetRewardsBalanceUseCase: YieldSupplyGetRewardsBalanceUseCase,
    private val getAccruingBalanceUseCase: GetAccruingBalanceUseCase,
    private val signCloreMessageUseCase: SignCloreMessageUseCase,
    private val isXpubSupportedUseCase: IsXpubSupportedUseCase,
    private val dynamicAddressesRepository: DynamicAddressesRepository,
    private val dynamicAddressesDelegateFactory: DynamicAddressesDelegate.Factory,
    private val isDynamicAddressesAvailableUseCase: IsDynamicAddressesAvailableUseCase,
    private val dialogFactory: TokenDetailsDialogFactory,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val singleAccountListSupplier: SingleAccountListSupplier,
    private val getWalletIconUseCase: GetWalletIconUseCase,
    private val walletIconUMConverter: WalletIconUMConverter,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val redesignStateController: TokenDetailsStateController,
    private val quickTopUpBlockFactory: QuickTopUpBlockFactory,
    private val getFixedTxHistoryItemsUseCase: GetFixedTxHistoryItemsUseCase,
    private val checkOnrampAvailabilityUseCase: CheckOnrampAvailabilityUseCase,
    private val onrampGetDefaultCurrencyUseCase: OnrampGetDefaultCurrencyUseCase,
    private val earnOverviewSupplier: EarnOverviewSupplier,
    private val tokenReceiveFeatureToggles: TokenReceiveFeatureToggles,
) : Model(),
    TokenDetailsClickIntents,
    YieldSupplyDepositedWarningComponent.ModelCallback {

    private val params = paramsContainer.require<TokenDetailsComponent.Params>()
    private val userWalletId: UserWalletId = params.userWalletId
    private val cryptoCurrency: CryptoCurrency = params.currency

    /** Token details context is static (single currency) — no amount filter. */
    val marketingRequest: Flow<MarketingBannerRequest?> = flowOf(
        MarketingBannerRequest(
            screen = MarketingScreen.TokenDetails(
                networkId = cryptoCurrency.network.rawId,
                contractAddress = (cryptoCurrency as? CryptoCurrency.Token)?.contractAddress.orEmpty(),
            ),
        ),
    )

    private val userWallet: UserWallet = getUserWalletUseCase(userWalletId).getOrNull()
        ?: error("UserWallet not found")

    private val marketPriceJobHolder = JobHolder()
    private val refreshStateJobHolder = JobHolder()
    private val buttonsJobHolder = JobHolder()
    private val stakingJobHolder = JobHolder()
    private val yieldSupplyBalanceJobHolder = JobHolder()
    private var accruingTickInputs: AccruingTickInputs? = null
    private val selectedAppCurrencyFlow: StateFlow<AppCurrency> = createSelectedAppCurrencyFlow()
    private val redesignBalanceJobHolder = JobHolder()
    private val redesignEarnJobHolder = JobHolder()

    private var cryptoCurrencyStatus: CryptoCurrencyStatus? = null
    private var account: Account.CryptoPortfolio? = null
    private var isBalanceLoadedEventSent = false
    private val warningsStatus = MutableStateFlow<CryptoCurrencyStatus?>(null)
    private var latestTokenActions: List<TokenActionsState.ActionState> = emptyList()

    val bottomSheetNavigation: SlotNavigation<TokenDetailsBottomSheetConfig> = SlotNavigation()
    val ratingSlotNavigation = SlotNavigation<RatingComponent.Params>()

    private val stateFactory = TokenDetailsStateFactory(
        currentStateProvider = Provider { uiState.value },
        appCurrencyProvider = Provider(selectedAppCurrencyFlow::value),
        cryptoCurrencyStatusProvider = Provider { cryptoCurrencyStatus },
        tokenDetailsClickIntents = this,
        networkHasDerivationUseCase = networkHasDerivationUseCase,
        getUserWalletUseCase = getUserWalletUseCase,
        userWalletId = userWalletId,
    )

    val uiState: StateFlow<TokenDetailsState>
        field = MutableStateFlow(stateFactory.getInitialState(cryptoCurrency))

    val redesignUiState: StateFlow<TokenDetailsUM> get() = redesignStateController.uiState

    val addFundsUiState: StateFlow<AddFundsUM>
        field = redesignStateController.uiState
            .map { it.addFundsUM }
            .stateIn(
                scope = modelScope,
                started = SharingStarted.Eagerly,
                initialValue = redesignStateController.value.addFundsUM,
            )

    val transferUiState: StateFlow<TransferUM>
        field = redesignStateController.uiState
            .map { it.transferUM }
            .stateIn(
                scope = modelScope,
                started = SharingStarted.Eagerly,
                initialValue = redesignStateController.value.transferUM,
            )

    // region Clore migration
    // TODO: Remove after Clore migration ends ([REDACTED_TASK_KEY])
    val cloreMigrationModel by lazy(mode = LazyThreadSafetyMode.NONE) {
        CloreMigrationModel(
            signCloreMessageUseCase = signCloreMessageUseCase,
            clipboardManager = clipboardManager,
            uiMessageSender = uiMessageSender,
            router = tokenDetailsRouter,
            userWallet = userWallet,
            cryptoCurrency = cryptoCurrency,
            coroutineScope = modelScope,
            dispatchers = dispatchers,
        )
    }
    // endregion

    // region Dynamic Addresses
    val dynamicAddressesDelegate by lazy(mode = LazyThreadSafetyMode.NONE) {
        dynamicAddressesDelegateFactory.create(
            userWallet = userWallet,
            cryptoCurrencyStatusProvider = Provider { cryptoCurrencyStatus },
            appCurrencyProvider = Provider { selectedAppCurrencyFlow.value },
            coroutineScope = modelScope,
            showBottomSheet = {
                bottomSheetNavigation.activate(TokenDetailsBottomSheetConfig.DynamicAddresses)
            },
            dismissBottomSheet = bottomSheetNavigation::dismiss,
            onDynamicAddressesStateChanged = ::onDynamicAddressesStateChanged,
        )
    }
    // endregion Dynamic Addresses

    private val notificationsAnalyticsSender by lazy(mode = LazyThreadSafetyMode.NONE) {
        TokenDetailsNotificationsAnalyticsSender(
            cryptoCurrency = cryptoCurrency,
            analyticsEventHandler = analyticsEventsHandler,
        )
    }

    private val currencyStatusAnalyticsSender by lazy(mode = LazyThreadSafetyMode.NONE) {
        TokenDetailsCurrencyStatusAnalyticsSender(analyticsEventsHandler)
    }

    init {
        initRedesign()
        updateTopBarMenu()
        initButtons()
        subscribeOnWarnings()
        updateContent()
        handleBalanceHiding()
        handleNavigationParam()
        observeQuickTopUpBlock()
    }

    private fun initButtons() {
        // we need also init buttons before start all loading to avoid buttons blocking
        modelScope.launch {
            val currentCryptoCurrencyStatus = getAccountCryptoCurrencyStatusUseCase.invokeSync(
                userWalletId = userWalletId,
                currency = cryptoCurrency,
            )
                .onSome { account = it.account }
                .getOrNull()
                ?.status

            currentCryptoCurrencyStatus?.let { status ->
                cryptoCurrencyStatus = status
                updateButtons(currencyStatus = status)
                updateWarnings(cryptoCurrencyStatus = status)
            }
        }
    }

    private fun updateContent() {
        subscribeOnCurrencyStatusUpdates()
        observeTickingBalance()
    }

    private fun handleBalanceHiding() {
        getBalanceHidingSettingsUseCase()
            .onEach { settings ->
                uiState.value = stateFactory.getStateWithUpdatedHidden(
                    isBalanceHidden = settings.isBalanceHidden,
                )
                redesignStateController.update { state ->
                    state.copy(isBalanceHidden = settings.isBalanceHidden)
                }
            }
            .launchIn(modelScope)
    }

    private fun updateButtons(currencyStatus: CryptoCurrencyStatus) {
        getCryptoCurrencyActionsUseCase(
            userWallet = userWallet,
            cryptoCurrencyStatus = currencyStatus,
        )
            .conflate()
            .distinctUntilChanged()
            .onEach { state ->
                latestTokenActions = state.states
                sendButtonsEvents(state.states)
                uiState.value = stateFactory.getManageButtonsState(actions = state.states)
                val networkSource = currencyStatus.value.sources.networkSource
                redesignStateController.update(
                    UpdateActionButtonsTransformer(
                        actions = state.states,
                        clickIntents = this@TokenDetailsModel,
                    ),
                )
                redesignStateController.update(
                    UpdateAddFundsTransformer(
                        actions = state.states,
                        networkSource = networkSource,
                        clickIntents = this@TokenDetailsModel,
                        onActionDispatched = bottomSheetNavigation::dismiss,
                    ),
                )
                redesignStateController.update(
                    UpdateTransferTransformer(
                        actions = state.states,
                        networkSource = networkSource,
                        clickIntents = this@TokenDetailsModel,
                        analyticsEventHandler = analyticsEventsHandler,
                        onActionDispatched = bottomSheetNavigation::dismiss,
                        isJointAccount = account is Account.Joint,
                    ),
                )
                redesignStateController.update(
                    UpdateZeroBalanceActionsTransformer(
                        actions = state.states,
                        clickIntents = this@TokenDetailsModel,
                    ),
                )
            }
            .flowOn(dispatchers.main)
            .launchIn(modelScope)
            .saveIn(buttonsJobHolder)
    }

    private fun sendButtonsEvents(states: List<TokenActionsState.ActionState>) {
        // for now send only for swap
        val swapState = states.firstOrNull { it is TokenActionsState.ActionState.Swap } ?: return
        if (swapState.unavailabilityReason != ScenarioUnavailabilityReason.None) {
            analyticsEventsHandler.send(
                TokenScreenAnalyticsEvent.ActionButtonDisabled(
                    token = cryptoCurrency.symbol,
                    status = swapState.unavailabilityReason.toReasonAnalyticsText(),
                    blockchain = cryptoCurrency.network.name,
                    action = "Swap",
                ),
            )
        }
    }

    private fun updateWarnings(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        warningsStatus.value = cryptoCurrencyStatus
    }

    private fun subscribeOnWarnings() {
        warningsStatus
            .filterNotNull()
            .flatMapLatest(::getStatusWarnings)
            .runningFold(initial = null, operation = ::reduceDisplayedWarnings)
            .filterNotNull()
            .onEach(::applyDisplayedWarnings)
            .launchIn(modelScope)
    }

    private fun getStatusWarnings(status: CryptoCurrencyStatus): Flow<StatusWarnings> = flow {
        val warnings = getCurrencyWarningsUseCase(
            userWalletId = userWalletId,
            currencyStatus = status,
            derivationPath = cryptoCurrency.network.derivationPath,
        )

        emitAll(
            warnings
                .distinctUntilChanged()
                .map { StatusWarnings(status = status, warnings = it) },
        )
    }

    private fun reduceDisplayedWarnings(previous: DisplayedWarnings?, current: StatusWarnings): DisplayedWarnings {
        val isOutdatedDataShown = nextOutdatedDataShown(
            hasOutdatedDataWarning = CryptoCurrencyWarning.UsedOutdatedDataWarning in current.warnings,
            source = current.status.value.sources.total,
            wasShown = previous?.isOutdatedDataShown == true,
        )
        val warnings = if (isOutdatedDataShown) {
            setOf<CryptoCurrencyWarning>(CryptoCurrencyWarning.UsedOutdatedDataWarning) + current.warnings
        } else {
            current.warnings
        }

        return DisplayedWarnings(
            status = current.status,
            warnings = warnings,
            isOutdatedDataShown = isOutdatedDataShown,
        )
    }

    /** A refresh resets the source from cache-only to cache, so the banner is kept until the data is actual */
    private fun nextOutdatedDataShown(
        hasOutdatedDataWarning: Boolean,
        source: StatusSource,
        wasShown: Boolean,
    ): Boolean = when {
        hasOutdatedDataWarning -> true
        source == StatusSource.ACTUAL -> false
        else -> wasShown
    }

    private fun applyDisplayedWarnings(displayed: DisplayedWarnings) {
        val updatedState = stateFactory.getStateWithNotifications(displayed.warnings)

        notificationsAnalyticsSender.send(
            displayedUiState = uiState.value,
            newNotifications = updatedState.notifications,
            cryptoCurrencyStatus = displayed.status,
        )
        uiState.value = updatedState

        redesignStateController.update(
            UpdateNotificationsTransformer(
                warnings = displayed.warnings,
                clickIntents = this@TokenDetailsModel,
                walletInteractionIcon = walletInterationIcon(userWallet),
            ),
        )
    }

    private fun subscribeOnCurrencyStatusUpdates() {
        getAccountCryptoCurrencyStatusUseCase(userWalletId, cryptoCurrency)
            .onEach { account = it.account }
            .map { it.status.right() }
            .distinctUntilChanged()
            .onEach { maybeCurrencyStatus ->
                uiState.value = stateFactory.getCurrencyLoadedBalanceState(maybeCurrencyStatus)
                maybeCurrencyStatus.onRight { status ->
                    sendOneTimeBalanceLoadedAnalyticsEvent(status)
                    cryptoCurrencyStatus = status
                    updateButtons(currencyStatus = status)
                    updateWarnings(status)
                    subscribeOnUpdateStakingInfo(status)
                }
                currencyStatusAnalyticsSender.send(maybeCurrencyStatus)
            }
            .flowOn(dispatchers.main)
            .launchIn(modelScope)
            .saveIn(marketPriceJobHolder)
    }

    /** The ticking total carries the currency symbol, so the selected currency restarts it too */
    private fun observeTickingBalance() {
        getAccountCryptoCurrencyStatusUseCase(userWalletId, cryptoCurrency)
            .map { it.status }
            .distinctUntilChanged()
            .combine(selectedAppCurrencyFlow) { status, appCurrency -> status to appCurrency }
            .onEach { (status, appCurrency) -> subscribeOnTickingBalance(status, appCurrency) }
            .flowOn(dispatchers.main)
            .launchIn(modelScope)
    }

    private fun subscribeOnTickingBalance(status: CryptoCurrencyStatus, appCurrency: AppCurrency) {
        val tickingBalance = when {
            status.value.yieldSupply?.isActive == true -> {
                accruingTickInputs = null
                if (yieldSupplyBalanceJobHolder.isActive && status.value.sources.networkSource != StatusSource.ACTUAL) {
                    return
                }
                yieldSupplyGetRewardsBalanceUseCase(status, appCurrency)
            }
            status.value.accruingContributions().isNotEmpty() -> {
                val inputs = AccruingTickInputs.of(status, appCurrency)
                if (yieldSupplyBalanceJobHolder.isActive && inputs == accruingTickInputs) return
                accruingTickInputs = inputs
                getAccruingBalanceUseCase(status, appCurrency).onEmpty { emit(YieldSupplyRewardBalance.empty()) }
            }
            else -> null
        }
        if (tickingBalance != null) {
            tickingBalance
                .onEach { formatted ->
                    uiState.value = stateFactory.getStateWithUpdatedYieldSupplyDisplayBalance(formatted)
                    redesignStateController.update(SetYieldSupplyBalanceTransformer(formatted))
                }
                .flowOn(dispatchers.main)
                .launchIn(modelScope)
                .saveIn(yieldSupplyBalanceJobHolder)
        } else {
            accruingTickInputs = null
            yieldSupplyBalanceJobHolder.cancel()
            uiState.value = stateFactory.getStateWithUpdatedYieldSupplyDisplayBalance(
                YieldSupplyRewardBalance.empty(),
            )
            redesignStateController.update(SetYieldSupplyBalanceTransformer(YieldSupplyRewardBalance.empty()))
        }
    }

    private fun updateTxHistory() {
        modelScope.launch { txHistoryContentUpdateEmitter.triggerUpdate() }
    }

    private fun subscribeOnUpdateStakingInfo(cryptoCurrencyStatus: CryptoCurrencyStatus) {
        getStakingAvailabilityUseCase(
            userWalletId = userWalletId,
            cryptoCurrency = cryptoCurrency,
        )
            .map { it.getOrElse { StakingAvailability.Unavailable } }
            .distinctUntilChanged()
            .onEach { availability ->
                val stakingEntryInfo = if (availability is StakingAvailability.Available) {
                    getStakingEntryInfoUseCase(
                        cryptoCurrencyId = cryptoCurrency.id,
                        symbol = cryptoCurrency.symbol,
                        stakingOption = availability.option,
                    ).getOrNull()
                } else {
                    null
                }

                uiState.update { state ->
                    stateFactory.getStakingInfoState(
                        state = state,
                        stakingEntryInfo = stakingEntryInfo,
                        stakingAvailability = availability,
                        cryptoCurrencyStatus = cryptoCurrencyStatus,
                    )
                }
            }
            .flowOn(dispatchers.main)
            .launchIn(modelScope)
            .saveIn(stakingJobHolder)
    }

    private fun updateTopBarMenu() {
        modelScope.launch(dispatchers.main) {
            val hasDerivations = networkHasDerivationUseCase(
                userWallet = userWallet,
                network = cryptoCurrency.network,
            ).getOrElse { false }

            val isSupported = isXpubSupported()
            val isDynamicAddressesAvailable = isSupported &&
                isDynamicAddressesAvailableUseCase(userWallet, cryptoCurrency)

            uiState.value = stateFactory.getStateWithUpdatedMenu(
                userWallet = userWallet,
                hasDerivations = hasDerivations,
                isSupported = isSupported,
                isDynamicAddressesAvailable = isDynamicAddressesAvailable,
            )
        }
    }

    private suspend fun isXpubSupported(): Boolean {
        return isXpubSupportedUseCase(userWalletId = userWalletId, network = cryptoCurrency.network)
    }

    private fun createSelectedAppCurrencyFlow(): StateFlow<AppCurrency> {
        return getSelectedAppCurrencyUseCase()
            .map { maybeAppCurrency ->
                maybeAppCurrency.getOrElse { AppCurrency.Default }
            }
            .stateIn(
                scope = modelScope,
                started = SharingStarted.Eagerly,
                initialValue = AppCurrency.Default,
            )
    }

    override fun onBackClick() {
        tokenDetailsRouter.popBackStack()
    }

    override fun onAddFundsClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonAddFunds(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                derivationIndex = getAccountIndexOrNull(),
            ),
        )
        bottomSheetNavigation.activate(
            TokenDetailsBottomSheetConfig.AddFunds(
                userWalletId = userWalletId,
                currency = cryptoCurrency,
            ),
        )
    }

    override fun onTransferClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonTransfer(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                derivationIndex = getAccountIndexOrNull(),
            ),
        )
        val amount = cryptoCurrencyStatus?.value?.amount
        if (amount == null || amount.signum() <= 0) {
            handleUnavailabilityReason(
                unavailabilityReason = ScenarioUnavailabilityReason.EmptyBalance(
                    withdrawalScenario = ScenarioUnavailabilityReason.WithdrawalScenario.SEND,
                ),
            )
            return
        }
        modelScope.launch {
            if (!isJointOperationSlotFree()) return@launch
            analyticsEventsHandler.send(
                TransferAnalyticsEvent.MethodScreenOpened(source = AnalyticsParam.ScreensSources.Token),
            )
            bottomSheetNavigation.activate(TokenDetailsBottomSheetConfig.Transfer)
        }
    }

    override fun onBuyClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonBuy(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                status = unavailabilityReason.toReasonAnalyticsText(),
                derivationIndex = getAccountIndexOrNull(),
            ),
        )

        if (handleUnavailabilityReason(unavailabilityReason = unavailabilityReason)) {
            return
        }
        val status = cryptoCurrencyStatus ?: return
        warnAboutBackupErrorOrProceed {
            modelScope.launch {
                router.push(
                    AppRoute.Onramp(
                        userWalletId = userWallet.walletId,
                        currency = status.currency,
                        source = OnrampSource.TOKEN_DETAILS,
                    ),
                )
            }
        }
    }

    override fun onQuickTopUpClick(amount: BigDecimal, currencyCode: String) {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonQuickTopUp(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                currency = currencyCode,
                value = amount.toInt().toString(),
            ),
        )
        warnAboutBackupErrorOrProceed {
            router.push(
                AppRoute.Onramp(
                    source = OnrampSource.TOKEN_DETAILS,
                    userWalletId = userWalletId,
                    currency = cryptoCurrency,
                    initialFiatAmount = amount,
                ),
            )
        }
    }

    private fun onQuickTopUpOtherClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonBuy(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                status = ScenarioUnavailabilityReason.None.toReasonAnalyticsText(),
                derivationIndex = getAccountIndexOrNull(),
            ),
        )
        warnAboutBackupErrorOrProceed {
            router.push(
                AppRoute.Onramp(
                    source = OnrampSource.TOKEN_DETAILS,
                    userWalletId = userWalletId,
                    currency = cryptoCurrency,
                ),
            )
        }
    }

    override fun onBuyCoinClick(cryptoCurrency: CryptoCurrency) {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonBuy(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                status = null,
                derivationIndex = getAccountIndexOrNull(),
            ),
        )
        tokenDetailsRouter.openTokenDetails(userWalletId = userWalletId, currency = cryptoCurrency)
    }

    /** Opens the given currency's Token Details on top of this screen (e.g. the refunded token from the tx details sheet). */
    fun openTokenDetails(currency: CryptoCurrency) {
        tokenDetailsRouter.openTokenDetails(userWalletId = userWalletId, currency = currency)
    }

    override fun onStakeBannerClick() {
        analyticsEventsHandler.send(TokenScreenAnalyticsEvent.StakingClicked(cryptoCurrency.symbol))
        openStaking()
    }

    override fun onReloadClick() {
        analyticsEventsHandler.send(TokenScreenAnalyticsEvent.ButtonReload(cryptoCurrency.symbol))
        updateTxHistory()
    }

    override fun onSendClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonSend(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                status = unavailabilityReason.toReasonAnalyticsText(),
                derivationIndex = getAccountIndexOrNull(),
            ),
        )

        if (handleUnavailabilityReason(unavailabilityReason = unavailabilityReason)) {
            return
        }
        modelScope.launch {
            if (!isJointOperationSlotFree()) return@launch
            if (needShowYieldSupplyDepositedWarningUseCase(cryptoCurrencyStatus)) {
                bottomSheetNavigation.activate(
                    configuration = TokenDetailsBottomSheetConfig.YieldSupplyWarning(
                        cryptoCurrency = cryptoCurrency,
                        tokenAction = TokenAction.Send,
                    ),
                )
            } else {
                sendCurrency()
            }
        }
    }

    /**
     * A joint account runs one operation per network at a time, so a busy slot stops the transfer at its button.
     * The send row checks again: the slot can fill while the transfer sheet is open. A slot that cannot be read
     * stops the transfer too — the app cannot tell whether the network is free.
     */
    private suspend fun isJointOperationSlotFree(): Boolean {
        val jointAccount = account as? Account.Joint ?: return true

        return when (getJointOperationSlotUseCase(account = jointAccount, network = cryptoCurrency.network)) {
            JointOperationSlot.FREE -> true
            JointOperationSlot.BUSY -> {
                showJointOperationSlotBusy()
                false
            }
            JointOperationSlot.UNKNOWN -> {
                uiMessageSender.send(SnackbarMessage(resourceReference(R.string.common_unknown_error)))
                false
            }
        }
    }

    private fun showJointOperationSlotBusy() {
        bottomSheetNavigation.activate(
            configuration = TokenDetailsBottomSheetConfig.JointOperationSlotBusy(
                networkName = cryptoCurrency.network.name,
            ),
        )
    }

    private fun sendCurrency() {
        val route = AppRoute.SendEntryPoint(
            currency = cryptoCurrency,
            userWalletId = userWallet.walletId,
        )

        router.push(route)
    }

    override fun onReceiveClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        cryptoCurrencyStatus?.value?.networkAddress ?: return

        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonReceive(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                status = unavailabilityReason.toReasonAnalyticsText(),
            ),
        )

        if (handleUnavailabilityReason(unavailabilityReason = unavailabilityReason)) {
            return
        }
        warnAboutBackupErrorOrProceed {
            modelScope.launch {
                if (needShowYieldSupplyWarning()) {
                    bottomSheetNavigation.activate(
                        configuration = TokenDetailsBottomSheetConfig.YieldSupplyWarning(
                            cryptoCurrency = cryptoCurrency,
                            tokenAction = TokenAction.Receive,
                        ),
                    )
                } else {
                    navigateToReceive()
                }
            }
        }
    }

    override fun onStakeClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        if (handleUnavailabilityReason(unavailabilityReason = unavailabilityReason)) {
            return
        }

        openStaking()
    }

    override fun onDynamicAddressesClick() = dynamicAddressesDelegate.openBottomSheet()

    override fun onDynamicAddressesFundsFoundLearnMoreClick() = dynamicAddressesDelegate.openBottomSheet()

    private fun onDynamicAddressesStateChanged() {
        updateTopBarMenu()
        modelScope.launch(dispatchers.main) {
            cryptoCurrencyBalanceFetcher.invokeAndAwait(userWalletId = userWalletId, currency = cryptoCurrency)
        }
    }

    override fun onGenerateExtendedKey() {
        modelScope.launch(dispatchers.main) {
            val extendedKey = getExtendedPublicKeyForCurrencyUseCase(
                userWalletId,
                cryptoCurrency.network,
            ).fold(
                ifLeft = { throwable ->
                    TangemLogger.e(throwable.cause?.localizedMessage.orEmpty())
                    ""
                },
                ifRight = { it },
            )
            if (extendedKey.isNotBlank()) {
                vibratorHapticManager.performOneTime(TangemHapticEffect.OneTime.Click)
                clipboardManager.setText(text = extendedKey, isSensitive = true)

                val message = resourceReference(R.string.wallet_notification_address_copied)
                uiMessageSender.send(message = SnackbarMessage(message = message))
            }
        }
    }

    override fun onSellClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonSell(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                status = unavailabilityReason.toReasonAnalyticsText(),
            ),
        )

        val fakedoorAction = JointAccountFakedoorAnalyticsEvent.Action.Sell
        if (handleUnavailabilityReason(unavailabilityReason, fakedoorAction = fakedoorAction)) {
            return
        }

        showErrorIfDemoModeOrElse {
            val status = cryptoCurrencyStatus ?: return@showErrorIfDemoModeOrElse

            modelScope.launch {
                getOfframpUrlUseCase(
                    userWalletId = userWalletId,
                    cryptoCurrencyStatus = status,
                    appCurrencyCode = selectedAppCurrencyFlow.value.code,
                ).onRight { url ->
                    urlOpener.openUrl(url)
                    analyticsEventsHandler.send(OfframpAnalyticsEvent.ScreenOpened)
                }
            }
        }
    }

    override fun onSwapClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        handleSwap(unavailabilityReason, checkYieldSupply = true)
    }

    override fun onAddFundsSwapClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        val gatedReason = if (unavailabilityReason == ScenarioUnavailabilityReason.JointAccount) {
            ScenarioUnavailabilityReason.None
        } else {
            unavailabilityReason
        }
        handleSwap(gatedReason, checkYieldSupply = true)
    }

    /**
     * Routes a tapped marketing-banner deeplink contextually for the current token, reusing the
     * regular buy intent (availability checks, yield-supply warning, analytics). Returns `false` for
     * other links, so the banner falls back to the generic deeplink launcher.
     */
    fun onMarketingBannerDeeplink(deeplink: String): Boolean = when (resolveMarketingDeeplink(deeplink)) {
        MarketingDeeplink.BUY -> {
            val reason = latestTokenActions
                .filterIsInstance<TokenActionsState.ActionState.Buy>()
                .firstOrNull()?.unavailabilityReason ?: ScenarioUnavailabilityReason.None
            onBuyClick(reason)
            true
        }
        MarketingDeeplink.EXTERNAL -> false
    }

    override fun onSwapAndSendClick(unavailabilityReason: ScenarioUnavailabilityReason) {
        val fakedoorAction = JointAccountFakedoorAnalyticsEvent.Action.SwapAndSend
        if (handleUnavailabilityReason(unavailabilityReason, fakedoorAction = fakedoorAction)) {
            return
        }

        router.push(
            AppRoute.SendEntryPoint(
                userWalletId = userWalletId,
                currency = cryptoCurrency,
                shouldStartWithSwap = true,
            ),
        )
    }

    private fun handleSwap(unavailabilityReason: ScenarioUnavailabilityReason, checkYieldSupply: Boolean) {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonWithParams.ButtonExchange(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                status = unavailabilityReason.toReasonAnalyticsText(),
                derivationIndex = getAccountIndexOrNull(),
            ),
        )

        val fakedoorAction = JointAccountFakedoorAnalyticsEvent.Action.Swap
        if (handleUnavailabilityReason(unavailabilityReason, fakedoorAction = fakedoorAction)) {
            return
        }

        modelScope.launch {
            if (checkYieldSupply && needShowYieldSupplyDepositedWarningUseCase(cryptoCurrencyStatus)) {
                bottomSheetNavigation.activate(
                    configuration = TokenDetailsBottomSheetConfig.YieldSupplyWarning(
                        cryptoCurrency = cryptoCurrency,
                        tokenAction = TokenAction.Swap,
                    ),
                )
            } else {
                router.push(swapRoute())
            }
        }
    }

    private fun swapRoute(): AppRoute.Swap = AppRoute.Swap(
        fromCryptoCurrency = cryptoCurrency,
        userWalletId = userWalletId,
        screenSource = AnalyticsParam.ScreensSources.Token.value,
        fromCurrencyPosition = if (account is Account.Joint) {
            AppRoute.Swap.CurrencyPosition.TO
        } else {
            AppRoute.Swap.CurrencyPosition.ANY
        },
    )

    override fun onHideClick() {
        analyticsEventsHandler.send(TokenScreenAnalyticsEvent.ButtonRemoveToken(cryptoCurrency.symbol))

        modelScope.launch {
            val canHide = isCryptoCurrencyCouldHideUseCase(
                userWalletId = userWalletId,
                cryptoCurrency = cryptoCurrency,
            )

            if (canHide) {
                dialogFactory.showConfirmHideToken(currency = cryptoCurrency, onConfirm = ::onHideConfirmed)
            } else {
                dialogFactory.showLinkedTokens(currency = cryptoCurrency)
            }
        }
    }

    override fun onHideConfirmed() {
        modelScope.launch {
            val accountId = account?.accountId

            if (accountId == null) {
                TangemLogger.e("Account ID is null, cannot hide currency ${cryptoCurrency.id}")
                return@launch
            }

            manageCryptoCurrenciesUseCase(accountId = accountId, remove = cryptoCurrency)
                .onLeft { TangemLogger.e("Error", it) }
                .onRight { tokenDetailsRouter.popBackStack() }
        }
    }

    override fun onExploreClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.ButtonExplore(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
                source = TokenScreenAnalyticsEvent.ButtonExplore.ExploreActionSource.Token,
            ),
        )
        showErrorIfDemoModeOrElse(action = ::openExplorer)
    }

    private fun getAccountIndexOrNull(): Int? {
        val personal = account as? Account.Personal ?: return null
        return if (personal.isMainAccount) null else personal.derivationIndex.value
    }

    private fun openExplorer() {
        val currencyStatus = cryptoCurrencyStatus ?: return

        modelScope.launch(dispatchers.main) {
            when (val addresses = currencyStatus.value.networkAddress) {
                is NetworkAddress.Selectable -> {
                    bottomSheetNavigation.activate(
                        configuration = TokenDetailsBottomSheetConfig.ChooseAddress(
                            currency = cryptoCurrency,
                            networkAddress = addresses,
                        ),
                    )
                }
                is NetworkAddress.Single -> {
                    tokenDetailsRouter.openUrl(
                        url = getExploreUrlUseCase(
                            userWalletId = userWalletId,
                            currency = cryptoCurrency,
                            addressType = AddressType.Default,
                        ),
                    )
                }
                null -> Unit
            }
        }
    }

    private fun showErrorIfDemoModeOrElse(action: () -> Unit) {
        if (userWallet is UserWallet.Cold && isDemoCardUseCase(cardId = userWallet.cardId)) {
            bottomSheetNavigation.dismiss()

            uiMessageSender.send(
                message = SnackbarMessage(message = resourceReference(R.string.alert_demo_feature_disabled)),
            )
        } else {
            action()
        }
    }

    override fun onAddressTypeSelected(addressModel: AddressModel) {
        modelScope.launch {
            tokenDetailsRouter.openUrl(
                url = getExploreUrlUseCase(
                    userWalletId = userWalletId,
                    currency = cryptoCurrency,
                    addressType = AddressType.valueOf(addressModel.type.name),
                ),
            )
            bottomSheetNavigation.dismiss()
        }
    }

    override fun onTransactionClick(txHash: String) {
        getExplorerTransactionUrlUseCase(
            txHash = txHash,
            currency = cryptoCurrency,
        ).fold(
            ifLeft = { TangemLogger.e(it.toString()) },
            ifRight = { tokenDetailsRouter.openUrl(url = it) },
        )
    }

    override fun onRefreshSwipe(isRefreshing: Boolean) {
        uiState.value = stateFactory.getRefreshingState()
        redesignStateController.update { state ->
            state.copy(pullToRefreshConfig = state.pullToRefreshConfig.copy(isRefreshing = true))
        }

        modelScope.launch(dispatchers.main) {
            listOf(
                async {
                    cryptoCurrencyBalanceFetcher.invokeAndAwait(userWalletId = userWalletId, currency = cryptoCurrency)
                },
                async {
                    updateTxHistory()
                    expressTransactionsEventListener.send(ExpressTransactionsEvent.Update)
                },
                async { fetchStakingOptionsUseCase() },
            ).awaitAll()
            uiState.value = stateFactory.getRefreshedState()
            redesignStateController.update { state ->
                state.copy(pullToRefreshConfig = state.pullToRefreshConfig.copy(isRefreshing = false))
            }
        }.saveIn(refreshStateJobHolder)
        ratingSlotNavigation.dismiss()
    }

    override fun onCloseRentInfoNotification() {
        uiState.value = stateFactory.getStateWithRemovedRentNotification()
    }

    private fun onAddFundsLongClick() {
        val copiedMessage = onCopyAddress() ?: return
        if (tokenReceiveFeatureToggles.isAddFundsReceiveEnabled) {
            uiMessageSender.send(
                TangemToastMessage(
                    label = copiedMessage,
                    appearance = TangemToast.Appearance.Success,
                    isClosable = false,
                ),
            )
        }
    }

    override fun onCopyAddress(): TextReference? {
        val networkAddress = cryptoCurrencyStatus?.value?.networkAddress ?: return null
        val addresses = networkAddress.availableAddresses.mapToAddressModels(cryptoCurrency).toImmutableList()
        val defaultAddress = addresses.firstOrNull()?.value ?: return null

        vibratorHapticManager.performOneTime(TangemHapticEffect.OneTime.Click)
        clipboardManager.setText(text = defaultAddress, isSensitive = true)
        analyticsEventsHandler.send(
            TokenReceiveNewAnalyticsEvent.ButtonCopyAddress(
                token = cryptoCurrency.symbol,
                blockchainName = cryptoCurrency.network.name,
                tokenReceiveSource = TokenReceiveCopyActionSource.Token,
            ),
        )
        return resourceReference(R.string.wallet_notification_address_copied)
    }

    override fun onRetryIncompleteTransactionClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.RevealTryAgain(
                tokenSymbol = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
            ),
        )
        modelScope.launch {
            retryIncompleteTransactionUseCase(
                userWallet = userWallet,
                currency = cryptoCurrency,
            ).fold(
                ifLeft = { e ->
                    val message = when (e) {
                        is IncompleteTransactionError.DataError -> e.message.orEmpty()
                        is IncompleteTransactionError.SendError -> {
                            when (val error = e.error) {
                                is SendTransactionError.UserCancelledError,
                                is SendTransactionError.CreateAccountUnderfunded,
                                is SendTransactionError.TangemSdkError,
                                is SendTransactionError.DemoCardError,
                                is SendTransactionError.GaslessFeeIncreased,
                                is SendTransactionError.SolanaGasless,
                                -> null
                                is SendTransactionError.DataError -> error.message
                                is SendTransactionError.BlockchainSdkError -> error.message
                                is SendTransactionError.NetworkError -> error.message
                                is SendTransactionError.UnknownError -> error.ex?.localizedMessage
                            }
                        }
                    }
                    if (message != null) {
                        dialogFactory.showError(text = stringReference(message))
                        TangemLogger.e(message)
                    }
                },
                ifRight = {
                    uiState.value = stateFactory.getStateWithRemovedKaspaIncompleteTransactionNotification()
                },
            )
        }
    }

    override fun onOpenTrustlineClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.Associate(
                tokenSymbol = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
            ),
        )
        modelScope.launch(dispatchers.mainImmediate) {
            openTrustlineUseCase(
                userWallet = userWallet,
                currency = cryptoCurrency,
            ).fold(
                ifLeft = { e ->
                    val message: TextReference? = when (e) {
                        is OpenTrustlineError.UnknownError -> e.message?.let { stringReference(it) }
                        is OpenTrustlineError.NotEnoughCoin -> resourceReference(
                            id = R.string.warning_token_required_min_coin_reserve,
                            formatArgs = wrappedList(e.amount, e.symbol),
                        )
                        is OpenTrustlineError.SendError -> when (val error = e.error) {
                            is SendTransactionError.UserCancelledError,
                            is SendTransactionError.CreateAccountUnderfunded,
                            is SendTransactionError.TangemSdkError,
                            is SendTransactionError.DemoCardError,
                            is SendTransactionError.GaslessFeeIncreased,
                            is SendTransactionError.SolanaGasless,
                            -> null
                            is SendTransactionError.DataError -> error.message
                            is SendTransactionError.BlockchainSdkError -> error.message
                            is SendTransactionError.NetworkError -> error.message
                            is SendTransactionError.UnknownError -> error.ex?.localizedMessage
                        }?.let { stringReference(it) }
                    }

                    if (message != null) {
                        dialogFactory.showError(text = message)
                    }
                },
                ifRight = { uiState.value = stateFactory.getStateWithRemovedRequiredTrustlineNotification() },
            )
        }
    }

    override fun onDismissIncompleteTransactionClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.RevealCancel(
                tokenSymbol = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
            ),
        )
        dialogFactory.showDismissIncompleteTransactionConfirm(
            onConfirm = ::onConfirmDismissIncompleteTransactionClick,
        )
    }

    override fun onConfirmDismissIncompleteTransactionClick() {
        modelScope.launch {
            dismissIncompleteTransactionUseCase(
                userWalletId = userWalletId,
                currency = cryptoCurrency,
            ).fold(
                ifLeft = { e ->
                    dialogFactory.showError(text = stringReference(e.message.orEmpty()))
                    TangemLogger.e("Error: $e")
                },
                ifRight = {
                    uiState.value = stateFactory.getStateWithRemovedKaspaIncompleteTransactionNotification()
                },
            )
        }
    }

    override fun onAssociateClick() {
        analyticsEventsHandler.send(
            TokenScreenAnalyticsEvent.Associate(
                tokenSymbol = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
            ),
        )
        modelScope.launch(dispatchers.io) {
            associateAssetUseCase(
                userWallet = userWallet,
                currency = cryptoCurrency,
            ).fold(
                ifLeft = { e ->
                    when (e) {
                        is AssociateAssetError.NotEnoughBalance -> {
                            dialogFactory.showError(
                                text =
                                resourceReference(
                                    id = R.string.warning_hedera_token_association_not_enough_hbar_message,
                                    formatArgs = wrappedList(e.feeCurrency.symbol),
                                ),
                            )
                        }
                        is AssociateAssetError.DataError -> {
                            dialogFactory.showError(text = stringReference(e.message.orEmpty()))
                            TangemLogger.e("Error: $e")
                        }
                    }
                },
                ifRight = { uiState.value = stateFactory.getStateWithRemovedHederaAssociateNotification() },
            )
        }
    }

    override fun onBalanceSelect(config: TokenBalanceSegmentedButtonConfig) {
        uiState.value = stateFactory.getStateWithUpdatedBalanceSegmentedButtonConfig(config)
    }

    fun activateRatingForExpressTx(
        txExternalId: String,
        providerName: String,
        txExternalUrl: String,
        userWalletIdStringValue: String,
    ) {
        ratingSlotNavigation.activate(
            RatingComponent.Params(
                txExternalId = txExternalId,
                providerName = providerName,
                txExternalUrl = txExternalUrl,
                userWalletId = UserWalletId(userWalletIdStringValue),
            ),
        )
    }

    override fun onYieldInfoClick() {
        analyticsEventsHandler.send(
            YieldSupplyAnalytics.EarnedFundsInfo(
                token = cryptoCurrency.symbol,
                blockchain = cryptoCurrency.network.name,
            ),
        )
        bottomSheetNavigation.activate(
            configuration = TokenDetailsBottomSheetConfig.YieldSupplyWarning(
                cryptoCurrency = cryptoCurrency,
                tokenAction = TokenAction.Info,
            ),
        )
    }

    override fun onStakingRegionUnavailableClick() {
        bottomSheetNavigation.activate(TokenDetailsBottomSheetConfig.RegionUnavailable)
    }

    private fun handleUnavailabilityReason(
        unavailabilityReason: ScenarioUnavailabilityReason,
        fakedoorAction: JointAccountFakedoorAnalyticsEvent.Action? = null,
    ): Boolean {
        if (unavailabilityReason == ScenarioUnavailabilityReason.None) return false

        if (unavailabilityReason == ScenarioUnavailabilityReason.JointAccount && fakedoorAction != null) {
            analyticsEventsHandler.send(
                JointAccountFakedoorAnalyticsEvent(
                    source = JointAccountFakedoorAnalyticsEvent.Source.Transfer,
                    action = fakedoorAction,
                    blockchain = cryptoCurrency.network.name,
                    token = cryptoCurrency.symbol,
                ),
            )
        }

        dialogFactory.showError(
            text = unavailabilityReason.getUnavailabilityReasonText(),
            title = unavailabilityReason.getUnavailabilityReasonTitle(),
        )

        return true
    }

    private fun warnAboutBackupErrorOrProceed(onProceed: () -> Unit) {
        backupErrorWarningSender.forWallet(scope = modelScope, userWallet = userWallet, onProceed = onProceed)
    }

    private fun openStaking() {
        modelScope.launch {
            getStakingAvailabilityUseCase.invokeSync(userWalletId, cryptoCurrency)
                .onRight { availability ->
                    val option = availability.optionOrNull
                    if (option != null) {
                        tokenDetailsRouter.openStaking(
                            userWalletId = userWalletId,
                            cryptoCurrency = cryptoCurrency,
                            integrationId = option.integrationId,
                        )
                    } else {
                        showStakingUnavailable()
                    }
                }
                .onLeft { showStakingUnavailable() }
        }
    }

    private fun showStakingUnavailable() {
        TangemLogger.e("Staking is unavailable for ${cryptoCurrency.name}")
        uiMessageSender.send(SnackbarMessage(resourceReference(R.string.staking_error_no_validators_title)))
    }

    private suspend fun configureReceiveAddresses(
        cryptoCurrencyStatus: CryptoCurrencyStatus?,
    ): TokenDetailsBottomSheetConfig? {
        cryptoCurrencyStatus ?: return null

        val notifications = buildList {
            if (isActiveYieldSupply()) {
                add(
                    TokenReceiveNotification(
                        title = R.string.yield_module_balance_info_sheet_title,
                        subtitle = R.string.yield_module_balance_info_sheet_subtitle,
                        isYieldSupplyNotification = true,
                    ),
                )
            }
        }

        val receiveConfig = receiveAddressesFactory.create(
            status = cryptoCurrencyStatus,
            userWalletId = userWalletId,
            notifications = notifications,
        ) ?: return null

        return TokenDetailsBottomSheetConfig.Receive(receiveConfig)
    }

    private suspend fun sendOneTimeBalanceLoadedAnalyticsEvent(cryptoCurrencyStatus: CryptoCurrencyStatus?) {
        if (isBalanceLoadedEventSent || cryptoCurrencyStatus == null) return

        val tokenBalance = when (val value = cryptoCurrencyStatus.value) {
            is CryptoCurrencyStatus.Custom,
            is CryptoCurrencyStatus.Loaded,
            is CryptoCurrencyStatus.NoQuote,
            -> {
                if (value.sources.networkSource.isActual()) {
                    val amount = value.amount
                    if (amount != null && !amount.isZero()) {
                        TokenBalance.Full
                    } else {
                        TokenBalance.Empty
                    }
                } else {
                    return
                }
            }
            is CryptoCurrencyStatus.NoAccount -> TokenBalance.Empty
            is CryptoCurrencyStatus.MissedDerivation -> TokenBalance.NoAddress

            is CryptoCurrencyStatus.NoAmount,
            is CryptoCurrencyStatus.Unreachable,
            -> TokenBalance.Error
            CryptoCurrencyStatus.Loading -> return
        }
        analyticsEventsHandler.send(
            event = TokenScreenAnalyticsEvent.DetailsScreenOpened(
                blockchain = cryptoCurrency.network.name,
                token = cryptoCurrency.symbol,
                tokenBalance = tokenBalance,
                isDynamicAddress = getIsDynamicAddressParam(),
            ),
        )
        isBalanceLoadedEventSent = true
    }

    private suspend fun getIsDynamicAddressParam(): Boolean? {
        if (!DynamicAddressesSupportedBlockchains.isSupportedByNetworkId(cryptoCurrency.network.rawId)) return null
        return dynamicAddressesRepository
            .isDynamicAddressesEnabledForNetwork(userWalletId, cryptoCurrency.network.id)
            .first()
    }

    private suspend fun needShowYieldSupplyWarning(): Boolean {
        return needShowYieldSupplyDepositedWarningUseCase(cryptoCurrencyStatus)
    }

    private fun isActiveYieldSupply(): Boolean {
        return cryptoCurrencyStatus?.value?.yieldSupply?.isActive == true
    }

    override fun onYieldSupplyWarningAcknowledged(tokenAction: TokenAction) {
        bottomSheetNavigation.dismiss()
        modelScope.launch {
            if (tokenAction != TokenAction.Info) {
                saveViewedYieldSupplyWarningUseCase(cryptoCurrency.name)
            }
            if (tokenAction == TokenAction.Receive) {
                saveViewedTokenReceiveWarningUseCase(cryptoCurrency.name)
            }
            when (tokenAction) {
                TokenAction.Receive -> navigateToReceive()
                TokenAction.Send -> sendCurrency()
                TokenAction.Swap -> router.push(swapRoute())
                TokenAction.Info -> Unit
            }
        }
    }

    private fun navigateToReceive() {
        modelScope.launch {
            configureReceiveAddresses(cryptoCurrencyStatus = cryptoCurrencyStatus)
                ?.let { bottomSheetNavigation.activate(it) }
        }
    }

    private fun handleNavigationParam() {
        when (params.navigationAction) {
            is NavigationAction.Staking -> openStaking()
            is NavigationAction.CloreMigration -> onCloreMigrationClick()
            is NavigationAction.YieldSupply,
            is NavigationAction.JointOperation,
            null,
            -> Unit
        }
    }

    // region Clore migration
    // TODO: Remove after Clore migration ends ([REDACTED_TASK_KEY])

    override fun onCloreMigrationClick() {
        cloreMigrationModel.onCloreMigrationClick()
        bottomSheetNavigation.activate(
            configuration = TokenDetailsBottomSheetConfig.CloreMigration,
        )
    }

    override fun onCloreSignMessage(message: String) = cloreMigrationModel.onCloreSignMessage(message)

    override fun onOpenCloreClaimPortal() = cloreMigrationModel.onOpenCloreClaimPortal()

    // endregion Clore migration

    private fun observeRedesignBalance() {
        getAccountCryptoCurrencyStatusUseCase(userWalletId, cryptoCurrency)
            .map { it.status }
            .distinctUntilChanged()
            .combine(selectedAppCurrencyFlow) { status, appCurrency -> status to appCurrency }
            .onEach { (status, appCurrency) ->
                redesignStateController.update(
                    SetBalanceTransformer(
                        status = status,
                        appCurrency = appCurrency,
                        onToggleBalanceType = ::toggleRedesignBalanceType,
                    ),
                )
            }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
            .saveIn(redesignBalanceJobHolder)
    }

    private fun toggleRedesignBalanceType() {
        redesignStateController.update(ToggleBalanceTypeTransformer())
    }

    private fun updateRedesignTopBarMenu() {
        modelScope.launch(dispatchers.main) {
            val hasDerivations = networkHasDerivationUseCase(
                userWallet = userWallet,
                network = cryptoCurrency.network,
            ).getOrElse { false }

            val isXpubSupported = isXpubSupported()
            val isDynamicAddressesAvailable = isXpubSupported &&
                isDynamicAddressesAvailableUseCase(userWallet, cryptoCurrency)

            redesignStateController.update(
                UpdateTopBarMenuTransformer(
                    userWallet = userWallet,
                    hasDerivations = hasDerivations,
                    isXpubSupported = isXpubSupported,
                    isDynamicAddressesAvailable = isDynamicAddressesAvailable,
                    clickIntents = this@TokenDetailsModel,
                ),
            )
        }
    }

    private fun initRedesign() {
        initRedesignState()
        observeRedesignBalance()
        updateRedesignTopBarMenu()
        observeRedesignTopBarTitle()
        observeRedesignStakingNotification()
    }

    private fun observeQuickTopUpBlock() {
        val statusFlow = getAccountCryptoCurrencyStatusUseCase(userWalletId, cryptoCurrency)
            .map { it.status }
            .distinctUntilChanged()

        combine(statusFlow, selectedAppCurrencyFlow) { status, appCurrency -> status to appCurrency }
            .flatMapLatest { (status, appCurrency) ->
                flow {
                    val amount = status.value.amount
                    if (amount == null || !amount.isZero()) {
                        emit(null)
                        return@flow
                    }
                    val isHistoryEmpty = getFixedTxHistoryItemsUseCase.getSync(
                        userWalletId = userWalletId,
                        currency = cryptoCurrency,
                    ).fold(
                        ifLeft = { true },
                        ifRight = { it.isEmpty() },
                    )
                    // Read the saved onramp currency BEFORE checkOnrampAvailabilityUseCase:
                    // the latter auto-persists the regional currency once the country is confirmed.
                    val selectedOnrampCurrency = onrampGetDefaultCurrencyUseCase().getOrNull()
                    val availability = checkOnrampAvailabilityUseCase(userWallet)
                    emit(
                        quickTopUpBlockFactory.build(
                            currencyStatus = status,
                            isHistoryEmpty = isHistoryEmpty,
                            onrampAvailability = availability,
                            selectedOnrampCurrency = selectedOnrampCurrency,
                            appCurrency = appCurrency,
                            onPresetClick = ::onQuickTopUpClick,
                            onOtherClick = ::onQuickTopUpOtherClick,
                        ),
                    )
                }
            }
            .onEach { block ->
                uiState.value = uiState.value.copy(quickTopUpBlock = block)
                redesignStateController.update { state -> state.copy(quickTopUpBlock = block) }
            }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
    }

    private fun observeRedesignStakingNotification() {
        val statusFlow = getAccountCryptoCurrencyStatusUseCase(userWalletId, cryptoCurrency)
            .map { it.status }
            .distinctUntilChanged()

        val availabilityFlow = getStakingAvailabilityUseCase(
            userWalletId = userWalletId,
            cryptoCurrency = cryptoCurrency,
        )
            .map { it.getOrElse { StakingAvailability.Unavailable } }
            .distinctUntilChanged()

        val entryInfoFlow = availabilityFlow.mapLatest { availability ->
            (availability as? StakingAvailability.Available)?.let { available ->
                getStakingEntryInfoUseCase(
                    cryptoCurrencyId = cryptoCurrency.id,
                    symbol = cryptoCurrency.symbol,
                    stakingOption = available.option,
                ).getOrNull()
            }
        }

        val isEarnBannerShownFlow = earnOverviewSupplier(userWalletId)
            .map { overviews -> overviews[cryptoCurrency.id]?.banner != null }
            .distinctUntilChanged()

        combine6(
            flow1 = statusFlow,
            flow2 = availabilityFlow,
            flow3 = entryInfoFlow,
            flow4 = selectedAppCurrencyFlow,
            flow5 = redesignStateController.isBalanceHidden,
            flow6 = isEarnBannerShownFlow,
        ) { status, availability, entryInfo, appCurrency, isBalanceHidden, isEarnBannerShown ->
            redesignStateController.update(
                UpdateStakingNotificationTransformer(
                    cryptoCurrencyStatus = status,
                    stakingAvailability = availability,
                    stakingEntryInfo = entryInfo,
                    appCurrency = appCurrency,
                    isBalanceHidden = isBalanceHidden,
                    isEarnBannerShown = isEarnBannerShown,
                    clickIntents = this,
                ),
            )
        }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
            .saveIn(redesignEarnJobHolder)
    }

    private fun initRedesignState() {
        redesignStateController.update(
            InitializeWithCryptoCurrencyTransformer(
                cryptoCurrency = cryptoCurrency,
                onBackClick = ::onBackClick,
                onRefreshSwipe = ::onRefreshSwipe,
            ),
        )
        redesignStateController.update(
            BindAddFundsActionButtonTransformer(
                onClick = ::onAddFundsClick,
                onLongClick = ::onAddFundsLongClick,
            ),
        )
        redesignStateController.update(BindTransferActionButtonTransformer(onClick = ::onTransferClick))
    }

    private fun observeRedesignTopBarTitle() {
        combine(
            flow = userWalletsListRepository.userWallets.filterNotNull(),
            flow2 = isAccountsModeEnabledUseCase.invoke(),
            flow3 = singleAccountListSupplier(userWalletId),
            flow4 = getAccountCryptoCurrencyStatusUseCase(userWalletId, cryptoCurrency)
                .map { status -> status.account }
                .distinctUntilChanged(),
        ) { wallets, accountsModeEnabled, accountList, currentAccount ->
            val currentWallet = wallets.firstOrNull { it.walletId == userWalletId } ?: userWallet
            TopBarTitleInputs(
                hasMultipleWallets = wallets.size > 1,
                hasMultipleAccounts = accountsModeEnabled && accountList.accounts.size > 1,
                walletName = currentWallet.name,
                deviceIconUM = walletIconUMConverter.convert(getWalletIconUseCase(currentWallet)),
                account = currentAccount,
            )
        }
            .distinctUntilChanged()
            .onEach { inputs ->
                redesignStateController.update(
                    SetTopBarTitleTransformer(
                        cryptoCurrency = cryptoCurrency,
                        hasMultipleWallets = inputs.hasMultipleWallets,
                        hasMultipleAccounts = inputs.hasMultipleAccounts,
                        walletName = inputs.walletName,
                        deviceIconUM = inputs.deviceIconUM,
                        account = inputs.account,
                    ),
                )
            }
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
    }

    private data class TopBarTitleInputs(
        val hasMultipleWallets: Boolean,
        val hasMultipleAccounts: Boolean,
        val walletName: String,
        val deviceIconUM: DeviceIconUM,
        val account: Account.CryptoPortfolio?,
    )

    private data class StatusWarnings(
        val status: CryptoCurrencyStatus,
        val warnings: Set<CryptoCurrencyWarning>,
    )

    private data class DisplayedWarnings(
        val status: CryptoCurrencyStatus,
        val warnings: Set<CryptoCurrencyWarning>,
        val isOutdatedDataShown: Boolean,
    )
}