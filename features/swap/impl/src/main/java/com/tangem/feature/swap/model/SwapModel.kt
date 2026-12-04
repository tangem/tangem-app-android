package com.tangem.feature.swap.model

import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.common.ui.notifications.NetworkFeeUnavailableAnalyticsEvent
import com.tangem.feature.stories.api.StoriesFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.features.onramp.deeplink.resolveMarketingDeeplink
import com.tangem.features.onramp.deeplink.toContextualRoute
import com.tangem.common.ui.backup.BackupErrorWarningSender
import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.common.ui.notifications.NetworkFeeUnavailableNoticeAnalytics
import com.tangem.common.ui.tokens.getUnavailabilityReasonText
import com.tangem.common.ui.tokens.getUnavailabilityReasonTitle
import com.tangem.core.analytics.api.AnalyticsErrorHandler
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.models.event.JointAccountFakedoorAnalyticsEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.core.ui.utils.parseBigDecimalOrNull
import com.tangem.core.ui.utils.parseToBigDecimal
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.account.status.producer.SingleAccountStatusProducer
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.account.status.supplier.SingleAccountStatusSupplier
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.account.status.utils.BalanceContributionsRefresher
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.express.models.ExpressOperationType
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SaveBlockchainErrorUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.BlockchainErrorInfo
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.feedback.models.NoMailAppError
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.feedback.pay.PaySupportSource
import com.tangem.domain.marketing.models.MarketingScreen
import com.tangem.domain.markets.RawMarketToken
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.account.derivationIndex
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isHotWallet
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.tangempay.WithdrawalResult
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.usecase.recents.RecordTokenTransferFromSwapUseCase
import com.tangem.domain.tangempay.utils.PaymentAccountStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.polymarket.PolymarketCollateralCurrencyFactory
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.collectibles.CollectiblesAccountError
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusFetcher
import com.tangem.domain.collectibles.usecase.WithdrawFromCollectiblesVaultUseCase
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.flow.PredictionWithdrawalTracker
import com.tangem.domain.polymarket.interactor.PredictionWithdrawalFailure
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.interactor.recordedNothing
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.domain.polymarket.model.PolymarketDepositAsset
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionWithdrawDestination
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PreparedPredictionWithdrawal
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionDepositCurrencyStatusesUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawDestinationsUseCase
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.domain.quotes.GetCurrencyUSDQuoteUseCase
import com.tangem.domain.quotes.IsHighNetworkFeeUseCase
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.settings.usercountry.models.UserCountry
import com.tangem.domain.settings.usercountry.models.needApplyFCARestrictions
import com.tangem.domain.stories.ShouldShowStoriesInteractor
import com.tangem.domain.stories.models.StoryContentIds
import com.tangem.domain.swap.SwapProviderHidingPolicy
import com.tangem.domain.swap.SwapProviderCollectiblesPolicy
import com.tangem.domain.swap.models.PredefinedPercentAmount
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.swap.usecase.CalculateAmountUseCase
import com.tangem.domain.tangempay.GetTangemPayCustomerIdUseCase
import com.tangem.domain.tangempay.TangemPayWithdrawWithSwapUseCase
import com.tangem.domain.tokens.GetMinimumTransactionAmountSyncUseCase
import com.tangem.domain.tokens.UpdateDelayedNetworkStatusUseCase
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.domain.transaction.combineTransactionFees
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.error.SolanaGaslessError
import com.tangem.domain.transaction.models.AssetRequirementsCondition
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.isGasless
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.domain.txhistory.fetcher.TxHistoryFetchTrigger
import com.tangem.domain.txhistory.usecase.GetExplorerTransactionUrlUseCase
import com.tangem.feature.swap.analytics.SwapEvents
import com.tangem.feature.swap.analytics.SwapFlowAnalyticsTracker
import com.tangem.feature.swap.analytics.SwapQuotePerformanceTracker
import com.tangem.feature.swap.analytics.toFeeTokenKind
import com.tangem.core.analytics.api.PerformanceTracer
import com.tangem.feature.swap.component.SwapFeeSelectorBlockComponent
import com.tangem.feature.swap.component.slippage.SwapSlippageComponent
import com.tangem.feature.swap.converters.CollectiblesSwapErrorConverter
import com.tangem.feature.swap.converters.CollectiblesTransferErrorConverter
import com.tangem.feature.swap.converters.SwapProviderResolver
import com.tangem.feature.swap.converters.SwapTransactionErrorStateConverter
import com.tangem.feature.swap.domain.AllowPermissionsHandler
import com.tangem.feature.swap.domain.GetSwapUiModeUseCase
import com.tangem.feature.swap.domain.ResolvedFlow
import com.tangem.feature.swap.domain.SetSwapUiModeUseCase
import com.tangem.feature.swap.domain.SwapInteractor
import com.tangem.feature.swap.domain.account.AccountUnderlyingCurrencies
import com.tangem.feature.swap.domain.fee.TransactionFeeResult
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.*
import com.tangem.feature.swap.domain.models.ui.*
import com.tangem.feature.swap.domain.quoteFlow
import com.tangem.feature.swap.domain.transfer.SwapTransferInteractor
import com.tangem.feature.swap.models.*
import com.tangem.feature.swap.models.states.ChooseProviderSheetSource
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.feature.swap.models.states.SwapNotificationUM
import com.tangem.feature.swap.router.SwapRoute
import com.tangem.feature.swap.ui.StateBuilder
import com.tangem.feature.swap.ui.transfer.SwapTransferStateBuilder
import com.tangem.feature.swap.utils.getContractAddress
import com.tangem.features.approval.api.GiveApprovalComponent
import com.tangem.features.approval.api.SelectApprovalTypeComponent
import com.tangem.features.commonfeatures.api.choosetoken.*
import com.tangem.features.marketing.api.MarketingBannerAmount
import com.tangem.features.marketing.api.MarketingBannerRequest
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorReloadTrigger
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.features.send.api.subcomponents.feeSelector.params.SponsoredFeeAvailability
import com.tangem.features.send.impl.R
import com.tangem.features.swap.SwapComponent
import com.tangem.features.swap.SwapFeatureToggles
import com.tangem.features.tangempay.components.PaySupportAddressComponent
import com.tangem.features.tokendetails.TokenDetailsFeatureEntry
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.lib.crypto.BlockchainUtils.isTron
import com.tangem.utils.Provider
import com.tangem.utils.coroutines.*
import com.tangem.utils.extensions.filterIf
import com.tangem.utils.logging.TangemLogger
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

@Suppress("LongParameterList", "LargeClass", "TooManyFunctions")
@Stable
@ModelScoped
internal class SwapModel @Inject constructor(
    paramsContainer: ParamsContainer,
    getUserCountryUseCase: GetUserCountryUseCase,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
    chooseTokenBridgeFactory: ChooseTokenBridge.Factory,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val analyticsErrorEventHandler: AnalyticsErrorHandler,
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase,
    private val updateDelayedCurrencyStatusUseCase: UpdateDelayedNetworkStatusUseCase,
    private val balanceContributionsRefresher: BalanceContributionsRefresher,
    private val getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val saveBlockchainErrorUseCase: SaveBlockchainErrorUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val paySupportRouting: PaySupportRouting,
    private val getMinimumTransactionAmountSyncUseCase: GetMinimumTransactionAmountSyncUseCase,
    private val getExplorerTransactionUrlUseCase: GetExplorerTransactionUrlUseCase,
    private val shouldShowStoriesInteractor: ShouldShowStoriesInteractor,
    private val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase,
    private val backupErrorWarningSender: BackupErrorWarningSender,
    private val collectiblesAccountStatusFetcher: CollectiblesAccountStatusFetcher,
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher,
    private val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter,
    private val appTxHistoryFetcher: AppTxHistoryFetcher,
    private val swapInteractor: SwapInteractor,
    private val swapTransferInteractor: SwapTransferInteractor,
    private val swapTransferStateBuilder: SwapTransferStateBuilder,
    private val urlOpener: UrlOpener,
    private val shareManager: ShareManager,
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
    private val tangemPayWithdrawWithSwapUseCase: TangemPayWithdrawWithSwapUseCase,
    private val isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork,
    private val feeSelectorReloadTrigger: FeeSelectorReloadTrigger,
    private val getTangemPayCustomerIdUseCase: GetTangemPayCustomerIdUseCase,
    private val appsFlyerRepository: AppsFlyerRepository,
    private val messageSender: UiMessageSender,
    private val initialCurrenciesResolver: InitialCurrenciesResolver,
    private val accountUnderlyingCurrencies: AccountUnderlyingCurrencies,
    private val multiAccountStatusListSupplier: MultiAccountStatusListSupplier,
    private val singleAccountStatusSupplier: SingleAccountStatusSupplier,
    private val getPredictionWithdrawDestinationsUseCase: GetPredictionWithdrawDestinationsUseCase,
    polymarketCollateralCurrencyFactory: PolymarketCollateralCurrencyFactory,
    private val submitPredictionWithdrawalInteractor: SubmitPredictionWithdrawalInteractor,
    private val withdrawFromCollectiblesVaultUseCase: WithdrawFromCollectiblesVaultUseCase,
    private val predictionWithdrawalTracker: PredictionWithdrawalTracker,
    private val predictionFundingWindow: PredictionFundingWindow,
    private val derivePolymarketAddressesUseCase: DerivePolymarketAddressesUseCase,
    private val allowPermissionsHandler: AllowPermissionsHandler,
    private val swapFeatureToggles: SwapFeatureToggles,
    private val getSwapUiModeUseCase: GetSwapUiModeUseCase,
    private val setSwapUiModeUseCase: SetSwapUiModeUseCase,
    private val calculateAmountUseCase: CalculateAmountUseCase,
    private val isHighNetworkFeeUseCase: IsHighNetworkFeeUseCase,
    private val getCurrencyUSDQuoteUseCase: GetCurrencyUSDQuoteUseCase,
    private val recordTokenTransferFromSwapUseCase: RecordTokenTransferFromSwapUseCase,
    private val predictionTopUpLimitsResolver: PredictionTopUpLimitsResolver,
    private val getPredictionDepositCurrencyStatusesUseCase: GetPredictionDepositCurrencyStatusesUseCase,
    private val polymarketWalletRelinker: PolymarketWalletRelinker,
    performanceTracer: PerformanceTracer,
) : Model() {

    private val params = paramsContainer.require<SwapComponent.Params>()

    private val initialCryptoCurrency = params.fromCryptoCurrency
    private val accountFlow = params.accountFlow

    private val isAccountFlowActive: Boolean
        get() = accountFlow != null

    private val isAccountTopUp: Boolean
        get() = isAccountFlowActive && accountFlow is AccountFlow.TopUp

    private val isTangemPayWithdrawFlow: Boolean
        get() = isAccountFlowActive && accountFlow is AccountFlow.Withdraw

    private val isPredictionWithdrawFlow: Boolean
        get() = accountFlow is AccountFlow.PredictionWithdraw

    private val isPredictionTopUpFlow: Boolean
        get() = accountFlow is AccountFlow.PredictionTopUp

    private val isCollectiblesTopUpFlow: Boolean
        get() = accountFlow is AccountFlow.CollectiblesTopUp

    private val isCollectiblesWithdrawFlow: Boolean
        get() = accountFlow is AccountFlow.CollectiblesWithdraw

    private val isMoneyTopUpFlow: Boolean
        get() = accountFlow is AccountFlow.MoneyTopUp

    private val isMoneyWithdrawFlow: Boolean
        get() = accountFlow is AccountFlow.MoneyWithdraw

    val isGaslessWithdrawal: Boolean
        get() = isTangemPayWithdrawal() || isPredictionWithdrawFlow || isCollectiblesWithdrawFlow

    private var isBalanceHidden = true

    private var isAccountsMode: Boolean = false

    private var predictionWithdrawDestinations: Map<CryptoCurrency.ID, PredictionWithdrawDestination>? = null

    private var predictionTopUpLimits: PredictionTopUpLimits? = null

    private val predictionWithdrawTargets: StateFlow<List<PredefinedTokenToAdd>> = MutableStateFlow(
        listOfNotNull(polymarketCollateralCurrencyFactory.createDepositTarget().toPredefinedToken()),
    )

    private val selectedAppCurrencyFlow: StateFlow<AppCurrency> = createSelectedAppCurrencyFlow()

    val chooseFromTokenBridge: ChooseTokenBridge = chooseTokenBridgeFactory.create(
        modelScope = modelScope,
        settings = when {
            // Withdrawal draws from the account itself, so the selector lists all of its issued tokens.
            isTangemPayWithdrawFlow ->
                ChooseTokenBridge.Settings.WithdrawFrom.copy(
                    isHideZeroBalanceFilterEnabled = true,
                    paymentAccountTokens = PaymentAccountTokens.IssuedTokens,
                )
            // Funding the account from itself is not an operation the user can make.
            isAccountTopUp ->
                ChooseTokenBridge.Settings.SwapFrom.copy(
                    paymentAccountTokens = PaymentAccountTokens.Hidden,
                )
            else -> ChooseTokenBridge.Settings.SwapFrom
        },
        analyticsPayload = setOf(
            ChooseTokenAnalyticsPayload.ScreensSources(ScreensSources.Swap.value),
        ),
    )
    val chooseToTokenBridge: ChooseTokenBridge = chooseTokenBridgeFactory.create(
        modelScope = modelScope,
        settings = when {
            // Withdrawals land in the portfolio, so the payment account is never a destination.
            isTangemPayWithdrawFlow || isMoneyWithdrawFlow ->
                ChooseTokenBridge.Settings.SwapTo.copy(paymentAccountTokens = PaymentAccountTokens.Hidden)
            // Topping up targets the account, so its issued tokens are the destinations.
            isAccountTopUp ->
                ChooseTokenBridge.Settings.SwapTo.copy(paymentAccountTokens = PaymentAccountTokens.IssuedTokens)
            isPredictionWithdrawFlow ->
                ChooseTokenBridge.Settings.SwapTo.copy(
                    chooserBlock = ChooserBlock.Predefined(predictionWithdrawTargets),
                    paymentAccountTokens = PaymentAccountTokens.Hidden,
                    isJointAccountsShown = false,
                )
            isCollectiblesWithdrawFlow ->
                ChooseTokenBridge.Settings.SwapTo.copy(
                    paymentAccountTokens = PaymentAccountTokens.Hidden,
                    isJointAccountsShown = false,
                )
            else -> ChooseTokenBridge.Settings.SwapTo
        },
        analyticsPayload = setOf(
            ChooseTokenAnalyticsPayload.ScreensSources(ScreensSources.Swap.value),
        ),
    )

    @VisibleForTesting
    internal val actions = createUiActions()

    /**
     * Read once so a tester-menu flip mid-session can't mix the old and new behaviour on one screen. Account flows
     * (top-up, withdraw) reuse this model but keep their fixed source and destination, so they stay on the old path.
     */
    private val isSourceAmountBeforeReceiveTokenEnabled =
        swapFeatureToggles.isSwapFromAmountBeforeToEnabled && accountFlow == null

    private val stateBuilder = StateBuilder(
        actions = actions,
        isBalanceHiddenProvider = Provider { isBalanceHidden },
        appCurrencyProvider = Provider(selectedAppCurrencyFlow::value),
        isAccountsModeProvider = Provider { isAccountsMode },
        isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
        predictionTopUpLimitsProvider = Provider { predictionTopUpLimits },
        isSourceAmountBeforeReceiveTokenEnabled = isSourceAmountBeforeReceiveTokenEnabled,
        isLiquidityWordingProvider = Provider { swapFeatureToggles.isSwapLiquidityImpactEnabled },
        isMaxFeeCoverageEnabled = Provider { swapFeatureToggles.isMaxFeeCoverageEnabled },
    )

    private val amountDebouncer = Debouncer()
    private val transferModeDebouncer = Debouncer()
    private val singleTaskScheduler = SingleTaskScheduler<Map<SwapProvider, SwapState>>()
    private val performanceTracker = SwapQuotePerformanceTracker(performanceTracer)
    private val flowAnalyticsTracker = SwapFlowAnalyticsTracker(
        analyticsEventHandler = analyticsEventHandler,
        isEnabled = { swapFeatureToggles.isMaxFeeCoverageEnabled },
    )

    val dataStateStateFlow = MutableStateFlow(SwapProcessDataState())
    var dataState
        get() = dataStateStateFlow.value
        set(value) {
            dataStateStateFlow.value = value
        }

    private val isTargetOnlyDestination: Boolean
        get() {
            val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus ?: return false
            return toSwapCurrencyStatus.isTargetOnly(
                isWithdrawSource = accountFlow.withdrawsFrom(toSwapCurrencyStatus.account),
            )
        }

    private val isReverseLocked: Boolean
        get() = isAccountFlowActive ||
            isPredictionWithdrawFlow ||
            isPredictionTopUpFlow ||
            isCollectiblesTopUpFlow ||
            isCollectiblesWithdrawFlow ||
            dataState.fromSwapCurrencyStatus?.account is Account.Prediction ||
            isTargetOnlyDestination

    /**
     * Request flow for the STANDALONE marketing banner shown on the swap screen.
     * Derives [MarketingScreen.Swap] from the live [dataStateStateFlow]; emits null until both the FROM and TO
     * currencies are chosen. [amountUsd] is the entered FROM amount converted via the FROM token's USD rate
     * ([getCurrencyUSDQuoteUseCase]); it stays null until both the amount and the USD quote are available.
     */
    val marketingRequest: Flow<MarketingBannerRequest?> = dataStateStateFlow.map { data ->
        val fromCurrency = data.fromSwapCurrencyStatus?.currency ?: return@map null
        val toCurrency = data.toSwapCurrencyStatus?.currency ?: return@map null
        val amountUsd = data.amount?.toBigDecimalOrNull()?.let { fromAmount ->
            val rawCurrencyId = fromCurrency.id.rawCurrencyId ?: return@let null
            getCurrencyUSDQuoteUseCase(rawCurrencyId)?.let { usdRate -> fromAmount * usdRate }
        }
        MarketingBannerRequest(
            screen = MarketingScreen.Swap(
                fromNetwork = fromCurrency.network.rawId,
                fromContractAddress = (fromCurrency as? CryptoCurrency.Token)?.contractAddress.orEmpty(),
                toNetwork = toCurrency.network.rawId,
                toContractAddress = (toCurrency as? CryptoCurrency.Token)?.contractAddress.orEmpty(),
            ),
            amount = amountUsd?.let(MarketingBannerAmount::Usd),
        )
    }

    private val networkFeeUnavailableNoticeAnalytics = NetworkFeeUnavailableNoticeAnalytics(
        analyticsEventHandler = analyticsEventHandler,
        source = NetworkFeeUnavailableAnalyticsEvent.Source.Swap,
    )

    private var _uiState: SwapStateHolder by mutableStateOf(
        stateBuilder.createInitialLoadingState().withAccountFlowPresentation(),
    )

    /**
     * Every assignment goes through the account-flow rules, including the initializer above: the first frame
     * is rendered before [initTokens] resolves, so seeding it raw would briefly show a reverse button and a
     * title that do not belong to a fixed-direction account flow.
     */
    var uiState: SwapStateHolder
        get() = _uiState
        internal set(value) {
            _uiState = value.withAccountFlowPresentation()
            networkFeeUnavailableNoticeAnalytics.onNotificationsUpdated(value.notifications)
        }

    val feeSelectorRepository = FeeSelectorRepository()

    private var feeSelectorGeneration = 0

    private val lastAmount = mutableStateOf(INITIAL_AMOUNT)
    private val lastReducedBalanceBy = mutableStateOf(BigDecimal.ZERO)
    private var isFeeChoosingInProgress = false
    private var feeOnChoosingStart: BigDecimal? = null

    /** Whether the user is currently entering a fiat amount in the "from" card (vs crypto). */
    private val isFiatInput = mutableStateOf(false)
    private var userCountry: UserCountry? = null

    private val fromTokenBalanceJobHolder = JobHolder()
    private val toTokenBalanceJobHolder = JobHolder()
    private val swapPairsJobHolder = JobHolder()
    private val amountValidationJob = JobHolder()
    private val quoteResultJob = JobHolder()
    private val feeQuoteUpdateJob = JobHolder()

    private var isAmountChangedByUser: Boolean = false
    private var lastPermissionNotificationTokens: Pair<String, String>? = null
    private var lastGeoRestrictionTokens: Pair<String, String>? = null
    private var lastNotEnoughFeeTokens: Pair<String, String>? = null
    private val lowSlippageNoticeAnalytics = LowSlippageNoticeAnalytics(analyticsEventHandler)

    private var preselectedFromCurrency: CryptoCurrency? = null
    private var preselectedToCurrency: CryptoCurrency? = null

    private var pendingDeeplinkProviderId: String? = params.providerId

    val isPermissionNotNeeded: Boolean
        get() {
            val permissionState = dataState.getCurrentLoadedSwapState()?.permissionState
            return permissionState == PermissionDataState.Empty ||
                permissionState is PermissionDataState.PermissionSettings
        }

    val flatSheetSlotNavigation = SlotNavigation<SwapBottomSheetRoute>()
    val glassSheetSlotNavigation = SlotNavigation<SwapBottomSheetRoute>()
    val paySupportSlotNavigation = SlotNavigation<PaySupportAddressComponent.Params>()

    internal val providersSheetSource: StateFlow<ChooseProviderSheetSource>
        field = MutableStateFlow(
            ChooseProviderSheetSource(
                selectedProviderId = "",
                allProviders = persistentListOf(),
                notification = null,
                availableFilters = persistentListOf(),
            ),
        )

    internal val approvalFullCallback = object : GiveApprovalComponent.Callback {
        override fun onApproveClick() {}

        override fun onApproveDone() {
            val fromContractAddress = dataState.fromSwapCurrencyStatus?.currency?.getContractAddress()
            if (fromContractAddress != null) {
                allowPermissionsHandler.addAddressToInProgress(
                    tokenAddress = fromContractAddress,
                    // the approval sheet approves the amount entered at the moment it was opened
                    approvedAmount = dataState.amount?.parseBigDecimalOrNull(),
                )
            }
            closeGlassSheet()
            updateWalletBalance()
            uiState = stateBuilder.loadingPermissionState(uiState)
            startLoadingQuotesFromLastState(isSilent = true)
        }

        override fun onApproveFailed() {
            closeGlassSheet()
            showAlert()
        }

        override fun onCancelClick() {
            closeGlassSheet()
            startLoadingQuotesFromLastState(isSilent = true)
        }
    }

    internal val approvalSelectorCallback = object : SelectApprovalTypeComponent.Callback {
        override fun onApproveTypeSelected(spenderAddress: String, approveType: ApproveType) {
            dataState = dataState.copy(
                selectedApproveTypes = dataState.selectedApproveTypes + (spenderAddress to approveType),
            )
            closeGlassSheet()

            val (swapState, permission) = dataState.lastLoadedSwapStates.firstNotNullOfOrNull { (_, state) ->
                if (state !is SwapState.QuotesLoadedState) return@firstNotNullOfOrNull null
                val permissionState = state.permissionState

                if (permissionState is PermissionDataState.PermissionSettings &&
                    permissionState.spenderAddress == spenderAddress
                ) {
                    state to permissionState
                } else {
                    null
                }
            } ?: return

            if (permission.type == approveType) return

            dataState = dataState.copy(
                lastLoadedSwapStates = dataState.lastLoadedSwapStates.toMutableMap().apply {
                    put(
                        swapState.swapProvider,
                        swapState.copy(permissionState = permission.copy(type = approveType)),
                    )
                },
            )
            if (resetFeeAdjustedRequestIfAny()) return
            modelScope.launch {
                feeSelectorRepository.state.value = FeeSelectorUM.Loading
                feeSelectorReloadTrigger.triggerLoadingState()
                feeSelectorReloadTrigger.triggerUpdate()
            }
        }

        override fun onCancelClick() {
            closeGlassSheet()
        }
    }

    init {
        subscribeToTokenSelection()

        modelScope.launch {
            val storyId = StoryContentIds.STORY_FIRST_TIME_SWAP.id
            if (shouldShowStoriesInteractor.invokeSync(storyId)) {
                router.push(
                    StoriesFeatureEntry(
                        storyId = storyId,
                        nextScreen = null,
                        screenSource = params.screenSource,
                    ),
                )
            }
        }

        userCountry = getUserCountryUseCase.invokeSync().getOrNull() ?: UserCountry.fromDeviceLocale()

        initTokens()
        observePredictionWithdrawDestinations()

        getBalanceHidingSettingsUseCase().onEach { settings ->
            isBalanceHidden = settings.isBalanceHidden
            uiState = stateBuilder.updateBalanceHiddenState(uiState, isBalanceHidden)
        }.launchIn(modelScope)

        modelScope.launch {
            val swapUIMode = getSwapUiModeUseCase()
            uiState = uiState.copy(swapUIMode = swapUIMode)
            analyticsEventHandler.send(SwapEvents.SwapType(swapUIMode))
        }
    }

    fun onMarketingBannerDeeplink(deeplink: String): Boolean {
        val fromCurrency = dataState.fromSwapCurrencyStatus?.currency ?: return false
        val marketing = resolveMarketingDeeplink(deeplink)
        val route = marketing.toContextualRoute(
            userWalletId = params.userWalletId,
            currency = fromCurrency,
        ) ?: return false
        router.push(route)
        return true
    }

    fun onStart() {
        startLoadingQuotesFromLastState(true)
    }

    fun onStop() {
        singleTaskScheduler.cancelTask()
    }

    override fun onDestroy() {
        singleTaskScheduler.cancelTask()
        swapInteractor.clearTronReapprovals()
        performanceTracker.onDestroy()
        flowAnalyticsTracker.onDestroy()
        super.onDestroy()
    }

    private fun subscribeToTokenSelection() {
        fun sendAnalytics(result: ChooseTokenResult, direction: String) {
            result.analyticsPayload.forEach { analyticPayload ->
                when (analyticPayload) {
                    is ChooseTokenAnalyticsPayload.IsMarketTokenSelected -> {
                        if (analyticPayload.value) {
                            analyticsEventHandler.send(
                                SwapEvents.ChoosePopularToken(
                                    direction = direction,
                                    currency = result.currency.currency,
                                ),
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }

        chooseFromTokenBridge.onCurrencyChosen.receiveAsFlow().onEach { result ->
            onTokenSelect(result = result, isFromDirection = true)
            sendAnalytics(result = result, direction = "From")
        }.launchIn(modelScope)

        chooseFromTokenBridge.onClose.receiveAsFlow().onEach {
            analyticsEventHandler.send(SwapEvents.ChooseTokenScreenResult(isTokenChosen = false))
            router.pop()
        }.launchIn(modelScope)

        chooseToTokenBridge.onCurrencyChosen.receiveAsFlow().onEach { result ->
            onTokenSelect(result, isFromDirection = false)
            sendAnalytics(result = result, direction = "To")
        }.launchIn(modelScope)

        chooseToTokenBridge.onClose.receiveAsFlow().onEach {
            analyticsEventHandler.send(SwapEvents.ChooseTokenScreenResult(isTokenChosen = false))
            router.pop()
        }.launchIn(modelScope)
    }

    private fun initTokens() {
        modelScope.launch(dispatchers.default) {
            isAccountsMode = isAccountsModeEnabledUseCase.invokeSync() ||
                isPredictionTopUpFlow ||
                isPredictionWithdrawFlow ||
                isCollectiblesTopUpFlow ||
                isCollectiblesWithdrawFlow ||
                isMoneyTopUpFlow ||
                isMoneyWithdrawFlow

            val (resolvedFromCurrencyStatus, resolvedToCurrencyStatus) = initialCurrenciesResolver(
                userWalletId = params.userWalletId,
                initialCryptoCurrency = initialCryptoCurrency,
                swapCurrencyPosition = params.fromCurrencyPosition,
                accountFlow = accountFlow,
                initialToCryptoCurrency = params.toCryptoCurrency,
            )

            val fromSwapCurrencyStatus = resolvedFromCurrencyStatus
            val toSwapCurrencyStatus = fromSwapCurrencyStatus
                ?.let { resolveAccountTopUpDestination(from = it, currentTo = resolvedToCurrencyStatus) }
                ?: resolvedToCurrencyStatus

            preselectedFromCurrency = fromSwapCurrencyStatus?.currency
            preselectedToCurrency = toSwapCurrencyStatus?.currency

            predictionTopUpLimits = resolvePredictionTopUpLimits(receiveCurrency = toSwapCurrencyStatus?.currency)

            analyticsEventHandler.send(
                SwapEvents.SwapScreenOpened(
                    fromCurrency = fromSwapCurrencyStatus?.currency,
                    toCurrency = toSwapCurrencyStatus?.currency,
                ),
            )

            dataState = dataState.copy(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
            )

            selectWalletInSelector(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
            )
            filterTokensFromSelector()

            if (fromSwapCurrencyStatus != null) {
                updateFeePaidCryptoCurrencyFor(fromSwapCurrencyStatus)
                subscribeToCoinBalanceUpdatesIfNeeded()
            }

            withContext(dispatchers.main) {
                uiState = stateBuilder.createInitialReadyState(
                    uiStateHolder = uiState,
                    emptyAmountState = SwapState.EmptyAmountState(
                        zeroAmountEquivalent = stringReference(
                            BigDecimal.ZERO.format {
                                fiat(
                                    fiatCurrencyCode = selectedAppCurrencyFlow.value.code,
                                    fiatCurrencySymbol = selectedAppCurrencyFlow.value.symbol,
                                )
                            },
                        ),
                    ),
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                )
            }

            applyDeeplinkInitialAmount(fromSwapCurrencyStatus)

            // Check swap availability if there is pair
            if (fromSwapCurrencyStatus != null && toSwapCurrencyStatus != null) {
                initSwapPairs(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                )
            }
        }
    }

    /**
     * Applies the FROM amount passed via the swap deeplink so the first quotes request uses it.
     * No-op when no amount was provided via [SwapComponent.Params.fromAmount] or the FROM currency
     * could not be resolved.
     */
    private suspend fun applyDeeplinkInitialAmount(fromSwapCurrencyStatus: SwapCurrencyStatus?) {
        val amount = params.fromAmount ?: return
        val from = fromSwapCurrencyStatus ?: return
        val cryptoValue = amount.toPlainString()
        lastAmount.value = cryptoValue
        withContext(dispatchers.main) {
            updateSourceAmountField(
                from = from,
                cryptoValue = cryptoValue,
                fieldValue = cryptoValue,
                isPastedAmount = true,
            )
        }
    }

    @Suppress("LongMethod")
    private suspend fun onTokenSelect(result: ChooseTokenResult, isFromDirection: Boolean) {
        val selectedUserWallet = result.wallet
        val selectedCurrencyStatus = result.currency
        val selectedAccount = result.account.account

        if (isFromDirection && selectedAccount is Account.Joint) {
            showJointAccountSwapSourceUnavailableAlert(currency = selectedCurrencyStatus.currency)
            return
        }

        val (fromSwapCurrencyStatus, toSwapCurrencyStatus) = if (isFromDirection) {
            val selectedFrom = SwapCurrencyStatus(
                userWallet = selectedUserWallet,
                status = selectedCurrencyStatus,
                account = selectedAccount,
            )
            selectedFrom to resolveAccountTopUpDestination(
                from = selectedFrom,
                currentTo = dataState.toSwapCurrencyStatus,
            )
        } else {
            dataState.fromSwapCurrencyStatus to SwapCurrencyStatus(
                userWallet = selectedUserWallet,
                status = selectedCurrencyStatus,
                account = selectedAccount,
            )
        }

        if (dataState.fromSwapCurrencyStatus != null) {
            isAmountChangedByUser = true
        }

        // Check whether pair was already selected
        if (fromSwapCurrencyStatus == dataState.fromSwapCurrencyStatus &&
            toSwapCurrencyStatus == dataState.toSwapCurrencyStatus
        ) {
            startLoadingQuotesFromLastState(true)
            return
        }

        sendPreselectedTokenChangedIfNeeded(
            isFromDirection = isFromDirection,
            selectedCurrency = selectedCurrencyStatus.currency,
        )

        val receiveLimits = if (toSwapCurrencyStatus?.currency == dataState.toSwapCurrencyStatus?.currency) {
            predictionTopUpLimits
        } else {
            resolvePredictionTopUpLimits(receiveCurrency = toSwapCurrencyStatus?.currency)
        }
        if (isSourceAmountBeforeReceiveTokenEnabled) invalidatePairQuotes()
        predictionTopUpLimits = receiveLimits
        dataState = dataStateForSelectedPair(
            isFromDirection = isFromDirection,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
        )
        filterTokensFromSelector()
        uiState = stateBuilder.updateCurrenciesState(
            uiStateHolder = uiState,
            emptyAmountState = SwapState.EmptyAmountState(
                zeroAmountEquivalent = stringReference(
                    BigDecimal.ZERO.format {
                        fiat(
                            fiatCurrencyCode = selectedAppCurrencyFlow.value.code,
                            fiatCurrencySymbol = selectedAppCurrencyFlow.value.symbol,
                        )
                    },
                ),
                isTransferMode = shouldTransfer(
                    fromSwapCurrency = fromSwapCurrencyStatus?.currency,
                    toSwapCurrency = toSwapCurrencyStatus?.currency,
                ),
            ),
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            shouldResetAmount = isFromDirection,
        )

        router.pop()

        subscribeToCoinBalanceUpdatesIfNeeded()

        if (isFromDirection && fromSwapCurrencyStatus != null) {
            updateFeePaidCryptoCurrencyFor(fromSwapCurrencyStatus)
        }

        // Check swap availability if there is pair
        if (fromSwapCurrencyStatus != null && toSwapCurrencyStatus != null) {
            initSwapPairs(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
            )
        }
    }

    /**
     * Hands each fee selector a repository that stops accepting results once the pair or amount changes, so a
     * dismissed selector can't write its fee into the next quote.
     */
    fun createFeeSelectorRepository(): SwapFeeSelectorBlockComponent.ModelRepositoryExtended {
        val generation = feeSelectorGeneration
        return object : SwapFeeSelectorBlockComponent.ModelRepositoryExtended by feeSelectorRepository {
            override fun onResult(newState: FeeSelectorUM) {
                if (generation == feeSelectorGeneration) feeSelectorRepository.onResult(newState)
            }
        }
    }

    private fun dataStateForSelectedPair(
        isFromDirection: Boolean,
        fromSwapCurrencyStatus: SwapCurrencyStatus?,
        toSwapCurrencyStatus: SwapCurrencyStatus?,
    ): SwapProcessDataState = when {
        isFromDirection -> {
            amountValidationJob.cancel()
            lastAmount.value = INITIAL_AMOUNT
            isFiatInput.value = false
            lastReducedBalanceBy.value = BigDecimal.ZERO
            SwapProcessDataState(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
            )
        }
        isSourceAmountBeforeReceiveTokenEnabled -> SwapProcessDataState(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            feePaidCryptoCurrency = dataState.feePaidCryptoCurrency,
            selectedApproveTypes = dataState.selectedApproveTypes,
            slippage = dataState.slippage,
        )
        else -> dataState.copy(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
        )
    }

    private fun invalidatePairQuotes() {
        transferModeDebouncer.release()
        swapPairsJobHolder.cancel()
        quoteResultJob.cancel()
        feeQuoteUpdateJob.cancel()
        feeSelectorRepository.isSmartGasPicked = null
        feeSelectorGeneration++
        amountDebouncer.release()
        singleTaskScheduler.destroyTask()
    }

    private fun sendPreselectedTokenChangedIfNeeded(isFromDirection: Boolean, selectedCurrency: CryptoCurrency) {
        val preselected = if (isFromDirection) preselectedFromCurrency else preselectedToCurrency
        if (preselected == null || preselected == selectedCurrency) return

        analyticsEventHandler.send(
            SwapEvents.PreselectedTokenChanged(
                direction = if (isFromDirection) "From" else "To",
                preSelectedToken = preselected,
                selectedToken = selectedCurrency,
            ),
        )

        if (isFromDirection) {
            preselectedFromCurrency = null
        } else {
            preselectedToCurrency = null
        }
    }

    @Suppress("LongMethod")
    private fun onChangeCardsClicked() {
        if (isReverseLocked || uiState.swapButton.isInProgress) return
        modelScope.launch {
            singleTaskScheduler.cancelTask()

            if (isSourceAmountBeforeReceiveTokenEnabled) invalidatePairQuotes()
            amountValidationJob.cancel()
            val newFromSwapCurrencyStatus = dataState.toSwapCurrencyStatus
            val newToSwapCurrencyStatus = dataState.fromSwapCurrencyStatus

            isAmountChangedByUser = true

            lastAmount.value = INITIAL_AMOUNT
            isFiatInput.value = false
            lastReducedBalanceBy.value = BigDecimal.ZERO

            dataState = SwapProcessDataState(
                fromSwapCurrencyStatus = newFromSwapCurrencyStatus,
                toSwapCurrencyStatus = newToSwapCurrencyStatus,
                pairs = dataState.pairs,
                selectedPairProviders = if (newFromSwapCurrencyStatus == null || newToSwapCurrencyStatus == null) {
                    emptyList()
                } else {
                    swapInteractor.findProvidersForPairWithCheck(
                        fromSwapCurrencyStatus = newFromSwapCurrencyStatus,
                        toSwapCurrencyStatus = newToSwapCurrencyStatus,
                        pairs = dataState.pairs,
                    )
                },
            )
            subscribeToCoinBalanceUpdatesIfNeeded()
            filterTokensFromSelector()
            uiState = stateBuilder.updateCurrenciesState(
                uiStateHolder = uiState,
                emptyAmountState = SwapState.EmptyAmountState(
                    zeroAmountEquivalent = stringReference(
                        BigDecimal.ZERO.format {
                            fiat(
                                fiatCurrencyCode = selectedAppCurrencyFlow.value.code,
                                fiatCurrencySymbol = selectedAppCurrencyFlow.value.symbol,
                            )
                        },
                    ),
                    isTransferMode = shouldTransfer(
                        fromSwapCurrency = newFromSwapCurrencyStatus?.currency,
                        toSwapCurrency = newToSwapCurrencyStatus?.currency,
                    ),
                ),
                fromSwapCurrencyStatus = newFromSwapCurrencyStatus,
                toSwapCurrencyStatus = newToSwapCurrencyStatus,
                shouldResetAmount = true,
            )

            if (newFromSwapCurrencyStatus != null && newToSwapCurrencyStatus != null) {
                updateFeePaidCryptoCurrencyFor(newFromSwapCurrencyStatus)
                val isUpdatedToTransferMode = isUpdatedToTransferMode(
                    fromSwapCurrencyStatus = newFromSwapCurrencyStatus,
                    toSwapCurrencyStatus = newToSwapCurrencyStatus,
                    fromTokenAmount = lastAmount.value,
                )
                if (isUpdatedToTransferMode) return@launch
                val toProvidersList = swapInteractor.findProvidersForPairWithCheck(
                    fromSwapCurrencyStatus = newFromSwapCurrencyStatus,
                    toSwapCurrencyStatus = newToSwapCurrencyStatus,
                    pairs = dataState.pairs,
                )
                if (toProvidersList.isEmpty()) {
                    handlePairUnavailable(
                        fromSwapCurrencyStatus = newFromSwapCurrencyStatus,
                        toSwapCurrencyStatus = newToSwapCurrencyStatus,
                    )
                } else {
                    startLoadingQuotes(
                        fromSwapCurrencyStatus = newFromSwapCurrencyStatus,
                        toSwapCurrencyStatus = newToSwapCurrencyStatus,
                        amount = lastAmount.value,
                        reduceBalanceBy = lastReducedBalanceBy.value,
                        toProvidersList = toProvidersList,
                    )
                }
            }
        }
    }

    private fun initSwapPairs(fromSwapCurrencyStatus: SwapCurrencyStatus, toSwapCurrencyStatus: SwapCurrencyStatus) {
        val isUpdatedToTransferMode = isUpdatedToTransferMode(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            fromTokenAmount = lastAmount.value,
        )
        if (isUpdatedToTransferMode) {
            analyticsEventHandler.send(
                event = SwapEvents.TransferModeSwitched(
                    fromCurrency = fromSwapCurrencyStatus.currency,
                    toCurrency = toSwapCurrencyStatus.currency,
                ),
            )
            return
        }
        dataState = dataState.copy(currentTransferState = null)
        modelScope.launch {
            uiState = stateBuilder.createInitialLoadingState(
                uiStateHolder = uiState,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
            )
            swapInteractor.getPair(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                filterProviderTypes = ExchangeProviderType.getSwapProviderTypes(),
            ).fold(
                ifLeft = { error ->
                    uiState = stateBuilder.createInitialErrorState(
                        uiStateHolder = uiState,
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        expressError = error,
                        onRetry = { retrySwapPairs(fromSwapCurrencyStatus, toSwapCurrencyStatus) },
                    )
                    TangemLogger.e("Error getting swap pair", error)
                },
                ifRight = { pairsRaw ->
                    val pairs = pairsRaw
                        .filterTangemPayProviders(
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            toSwapCurrencyStatus = toSwapCurrencyStatus,
                        )
                        .filterCollectiblesTopUpProviders()
                        .filterCollectiblesWithdrawalProviders(
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            toSwapCurrencyStatus = toSwapCurrencyStatus,
                        )
                    val providerList = swapInteractor.findProvidersForPairWithCheck(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        toSwapCurrencyStatus = toSwapCurrencyStatus,
                        pairs = pairs,
                    )
                    if (providerList.isEmpty()) {
                        handlePairUnavailable(
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            toSwapCurrencyStatus = toSwapCurrencyStatus,
                        )
                    } else {
                        updateCurrenciesStateAndStartLoadingQuotes(
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            toSwapCurrencyStatus = toSwapCurrencyStatus,
                            pairs = pairs,
                            providerList = providerList,
                        )
                    }
                },
            )
        }.saveIn(swapPairsJobHolder)
    }

    private fun updateCurrenciesStateAndStartLoadingQuotes(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        pairs: List<SwapPairLeast>,
        providerList: List<SwapProvider>,
    ) {
        uiState = stateBuilder.updateCurrenciesState(
            uiStateHolder = uiState,
            emptyAmountState = SwapState.EmptyAmountState(
                zeroAmountEquivalent = stringReference(
                    BigDecimal.ZERO.format {
                        fiat(
                            fiatCurrencyCode = selectedAppCurrencyFlow.value.code,
                            fiatCurrencySymbol = selectedAppCurrencyFlow.value.symbol,
                        )
                    },
                ),
                isTransferMode = shouldTransfer(
                    fromSwapCurrency = fromSwapCurrencyStatus.currency,
                    toSwapCurrency = toSwapCurrencyStatus.currency,
                ),
            ),
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            shouldResetAmount = false,
        )
        dataState = dataState.copy(
            pairs = pairs,
            selectedPairProviders = providerList,
        )
        revalidateRetainedAmountIfNeeded()
        startLoadingQuotes(
            amount = lastAmount.value,
            reduceBalanceBy = lastReducedBalanceBy.value,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            toProvidersList = providerList,
        )
    }

    private fun isUpdatedToTransferMode(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        fromTokenAmount: String,
        forceUpdate: Boolean = true,
    ): Boolean {
        val shouldTransferInsteadOfSwap = shouldTransfer(
            fromSwapCurrencyStatus.currency,
            toSwapCurrencyStatus.currency,
        )
        if (shouldTransferInsteadOfSwap) {
            transferModeDebouncer.debounce(
                coroutineScope = modelScope,
                waitMs = DEBOUNCE_AMOUNT_DELAY,
                forceUpdate = forceUpdate,
            ) {
                singleTaskScheduler.destroyTask()
                swapPairsJobHolder.cancel()
                updateTransferUIState(fromSwapCurrencyStatus, toSwapCurrencyStatus, fromTokenAmount)
            }
        }
        return shouldTransferInsteadOfSwap
    }

    private fun shouldTransfer(fromSwapCurrency: CryptoCurrency?, toSwapCurrency: CryptoCurrency?): Boolean {
        return isPredictionWithdrawFlow ||
            swapTransferInteractor.shouldTransferInsteadOfSwap(fromSwapCurrency, toSwapCurrency)
    }

    private suspend fun updateTransferUIState(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        fromTokenAmount: String,
    ) {
        val feePaidCryptoCurrency = dataState.feePaidCryptoCurrency
        val selectedSwapFee = getSelectedSwapFee()
        val selectedFee = selectedSwapFee?.fee
        val swapState = swapTransferInteractor.updateTransfer(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            fromTokenAmount = fromTokenAmount,
            feePaidCurrencyStatus = feePaidCryptoCurrency,
            fee = selectedFee,
        )
        uiState = swapTransferStateBuilder.updateTransferTitle(uiState)
        when (swapState) {
            is SwapState.EmptyAmountState -> setupEmptyAmountUiState(swapState, fromSwapCurrencyStatus)
            is SwapState.Transfer -> {
                dataState = dataState.copy(
                    amount = fromTokenAmount,
                    currentTransferState = swapState,
                )
                uiState = swapTransferStateBuilder.createTransferState(
                    actions = actions,
                    transferState = swapState,
                    uiStateHolder = uiState,
                    feePaidCryptoCurrencyStatus = feePaidCryptoCurrency,
                    feeSelectorUM = feeSelectorRepository.state.value.takeUnless { isGaslessWithdrawal },
                    isHighNetworkFee = isHighNetworkFee(selectedSwapFee),
                    predictionTopUpLimits = predictionTopUpLimits,
                )
                when {
                    uiState.successState != null -> Unit
                    isGaslessWithdrawal -> refreshTransferUIStateIfNeeded()
                    else -> {
                        feeSelectorRepository.state.value = FeeSelectorUM.Loading
                        feeSelectorReloadTrigger.triggerUpdate()
                    }
                }
            }
            is SwapState.QuotesLoadedState, is SwapState.SwapError -> Unit
        }
    }

    private fun refreshTransferUIStateIfNeeded(
        feePaidCryptoCurrencyStatus: CryptoCurrencyStatus? = null,
        fee: Fee? = null,
    ) {
        val from = dataState.fromSwapCurrencyStatus ?: return
        val to = dataState.toSwapCurrencyStatus ?: return
        if (!shouldTransfer(from.currency, to.currency)) return
        val currentTransferState = dataState.currentTransferState ?: return
        val amount = dataState.amount ?: return
        modelScope.launch {
            // The cached currentTransferState may have been built when the fee selector
            // had not loaded yet (fee=null). Recompute it with the freshly-loaded fee so
            // isFeeCoverage and sendingAmount reflect the actual fee, otherwise the fee
            // coverage notification stays hidden on first Max click.
            val refreshed = swapTransferInteractor.updateTransfer(
                fromSwapCurrencyStatus = from,
                toSwapCurrencyStatus = to,
                fromTokenAmount = amount,
                feePaidCurrencyStatus = feePaidCryptoCurrencyStatus,
                fee = fee,
            ) as? SwapState.Transfer ?: currentTransferState
            dataState = dataState.copy(
                currentTransferState = refreshed,
                feePaidCryptoCurrency = feePaidCryptoCurrencyStatus ?: dataState.feePaidCryptoCurrency,
            )
            uiState = swapTransferStateBuilder.updateTransferButtonEnableState(
                dataState = dataState,
                transferState = refreshed,
                actions = actions,
                uiStateHolder = uiState,
                feePaidCryptoCurrencyStatus = feePaidCryptoCurrencyStatus ?: dataState.feePaidCryptoCurrency,
                fee = fee,
                isTangemPayWithdrawal = isGaslessWithdrawal,
                feeSelectorUM = feeSelectorRepository.state.value.takeUnless { isGaslessWithdrawal },
                isHighNetworkFee = isHighNetworkFee(getSelectedSwapFee()),
                predictionTopUpLimits = predictionTopUpLimits,
            )
        }
    }

    private fun retrySwapPairs(fromSwapCurrencyStatus: SwapCurrencyStatus, toSwapCurrencyStatus: SwapCurrencyStatus) {
        if (swapPairsJobHolder.isActive) return
        initSwapPairs(fromSwapCurrencyStatus, toSwapCurrencyStatus)
    }

    private fun subscribeToCoinBalanceUpdatesIfNeeded() {
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
        val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus
        if (fromSwapCurrencyStatus != null) {
            subscribeToCoinBalanceUpdates(
                swapCurrencyStatus = fromSwapCurrencyStatus,
                isFromCurrency = true,
            )
        } else {
            fromTokenBalanceJobHolder.cancel()
        }

        if (toSwapCurrencyStatus != null) {
            subscribeToCoinBalanceUpdates(
                swapCurrencyStatus = toSwapCurrencyStatus,
                isFromCurrency = false,
            )
        } else {
            toTokenBalanceJobHolder.cancel()
        }
    }

    private fun startLoadingQuotes(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amount: String,
        reduceBalanceBy: BigDecimal,
        toProvidersList: List<SwapProvider>,
        isSilent: Boolean = false,
        updateFeeBlock: Boolean = true,
        firstTickProviders: List<SwapProvider>? = null,
    ) {
        if (isSourceAmountBeforeReceiveTokenEnabled) {
            quoteResultJob.cancel()
            feeQuoteUpdateJob.cancel()
        }
        val quoteKey = SlippageQuoteKey(fromSwapCurrencyStatus, toSwapCurrencyStatus, amount)
        resetCustomSlippageIfQuoteChanged(quoteKey)
        dataState = dataState.copy(
            amount = amount,
            reduceBalanceBy = reduceBalanceBy,
            feeAdjustedRequest = dataState.feeAdjustedRequest?.takeIf { it.quoteKey == quoteKey },
        )
        singleTaskScheduler.cancelTask()
        if (amount.isBlank()) {
            setupBlankAmountUiState(fromSwapCurrencyStatus)
            return
        }

        if (toProvidersList.isEmpty()) {
            modelScope.launch {
                handlePairUnavailable(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                )
            }
            return
        }
        if (!isSilent) {
            uiState = stateBuilder.createQuotesLoadingState(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                uiStateHolder = uiState,
            )
            feeSelectorRepository.state.value = FeeSelectorUM.Loading
            performanceTracker.onLoadingStarted(toProvidersList.size)
            flowAnalyticsTracker.onAmountEntered()
        }
        singleTaskScheduler.scheduleTask(
            modelScope,
            loadQuotesTask(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                amount = amount,
                requestAmount = dataState.requestAmount ?: amount,
                reduceBalanceBy = reduceBalanceBy,
                toProvidersList = toProvidersList,
                updateFeeBlock = updateFeeBlock,
                firstTickProviders = firstTickProviders,
            ),
        )
    }

    private fun startLoadingQuotesFromLastState(
        isSilent: Boolean = false,
        updateFeeBlock: Boolean = true,
        firstTickProviders: List<SwapProvider>? = null,
    ) {
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
        val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus
        val amount = dataState.amount
        if (fromSwapCurrencyStatus != null && toSwapCurrencyStatus != null && amount != null) {
            val isUpdatedToTransferMode = isUpdatedToTransferMode(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                fromTokenAmount = lastAmount.value,
            )
            if (isUpdatedToTransferMode) return
            startLoadingQuotes(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                amount = amount,
                isSilent = isSilent,
                reduceBalanceBy = dataState.reduceBalanceBy,
                toProvidersList = dataState.selectedPairProviders,
                updateFeeBlock = updateFeeBlock,
                firstTickProviders = firstTickProviders,
            )
        }
    }

    private suspend fun updateFeePaidCryptoCurrencyFor(fromSwapCurrencyStatus: SwapCurrencyStatus) {
        val fromCryptoCurrency = fromSwapCurrencyStatus.currency
        val fromAccount = fromSwapCurrencyStatus.account
        val feePaidCryptoCurrency = if (fromAccount is Account.Payment || fromAccount is Account.Money) {
            fromSwapCurrencyStatus.status
        } else {
            getFeePaidCryptoCurrencyStatusSyncUseCase(
                userWalletId = fromSwapCurrencyStatus.userWalletId,
                cryptoCurrencyStatus = fromSwapCurrencyStatus.status,
            ).onLeft {
                TangemLogger.e(
                    messageString = "Unable to get fee paid crypto currency status for ${fromCryptoCurrency.id}",
                    shouldSanitize = false,
                )
            }.onRight { currencyStatus ->
                if (currencyStatus == null) {
                    TangemLogger.e(
                        messageString = "Fee paid crypto currency status is null for ${fromCryptoCurrency.id}",
                        shouldSanitize = false,
                    )
                }
            }.getOrNull() ?: fromSwapCurrencyStatus.status
        }

        dataState = dataState.copy(feePaidCryptoCurrency = feePaidCryptoCurrency)
    }

    @Suppress("LongMethod")
    private fun loadQuotesTask(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        amount: String,
        requestAmount: String,
        reduceBalanceBy: BigDecimal,
        toProvidersList: List<SwapProvider>,
        updateFeeBlock: Boolean = true,
        firstTickProviders: List<SwapProvider>? = null,
    ): PeriodicTask<Map<SwapProvider, SwapState>> {
        var shouldUpdateFeeBlock = updateFeeBlock
        var nextTickProviders = firstTickProviders ?: toProvidersList
        return PeriodicTask(
            delay = UPDATE_DELAY,
            task = {
                val tickProviders = nextTickProviders
                nextTickProviders = toProvidersList
                uiState = stateBuilder.createSilentLoadState(uiState)
                runCatching(dispatchers.default) {
                    suspend fun quote(providers: List<SwapProvider>) = swapInteractor.findBestQuote(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        toSwapCurrencyStatus = toSwapCurrencyStatus,
                        providers = providers,
                        amountToSwap = requestAmount,
                        reduceBalanceBy = reduceBalanceBy,
                        customSlippage = dataState.slippage.customOrNull,
                        quoteDefaultSlippages = dataState.currentQuoteDefaultSlippages,
                        intentId = params.intentId,
                    )
                    val quoted = quote(tickProviders)
                    val skippedProviders = toProvidersList - tickProviders.toSet()
                    // Kept states were quoted for the previous amount: if none of this tick's quotes is usable,
                    // selection would fall back to one of them, so the rest are quoted now instead.
                    if (skippedProviders.isNotEmpty() && quoted.consideredProvidersStates().isEmpty()) {
                        quoted + quote(skippedProviders)
                    } else {
                        quoted
                    }
                }.map { quoted -> quoted.withLastStatesOf(toProvidersList) }
            },
            onSuccess = { providersState ->
                modelScope.launch {
                    performanceTracker.onLoadingFinished(
                        hasError = providersState.values.none { it is SwapState.QuotesLoadedState },
                    )

                    if (providersState.isNotEmpty()) {
                        rememberQuoteDefaultSlippages(
                            quoteKey = SlippageQuoteKey(fromSwapCurrencyStatus, toSwapCurrencyStatus, amount),
                            states = providersState,
                        )
                        val restoredStates = providersState.withRememberedApproveTypes()
                        val (provider, state) = applyDeeplinkProviderOverride(
                            selected = updateLoadedQuotes(restoredStates),
                            loadedStates = restoredStates,
                        )

                        if (feeSelectorRepository.state.value is FeeSelectorUM.Content &&
                            state is SwapState.QuotesLoadedState
                        ) {
                            val swapFee = getSelectedSwapFee() ?: return@launch
                            val patchedState = withContext(dispatchers.default) {
                                swapInteractor.applySwapFee(
                                    state = state,
                                    fee = swapFee,
                                    lastReducedBalanceBy = lastReducedBalanceBy.value,
                                    enteredAmount = enteredSwapAmount(),
                                )
                            }
                            val patchedStates = dataState.lastLoadedSwapStates.toMutableMap().apply {
                                put(provider, patchedState)
                            }
                            dataState = dataState.copy(lastLoadedSwapStates = patchedStates)
                            if (requoteIfFeeAdjustedAmountChanged(patchedState)) return@launch
                            setupLoadedState(
                                provider = provider,
                                state = patchedState,
                                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                                toSwapCurrencyStatus = toSwapCurrencyStatus,
                            )
                        } else {
                            setupLoadedState(
                                provider = provider,
                                state = state,
                                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                                toSwapCurrencyStatus = toSwapCurrencyStatus,
                            )
                        }

                        val successStates = dataState.getLastLoadedSuccessStates()
                        val pricesLowerBest = getPricesLowerBest(provider.providerId, successStates)
                        providersSheetSource.update { source ->
                            stateBuilder.updateProvidersSheetSource(
                                source = source,
                                pricesLowerBest = pricesLowerBest,
                                tokenSwapInfoForProviders = successStates.entries
                                    .associate { it.key.providerId to it.value.toTokenInfo },
                            )
                        }
                        if (shouldUpdateFeeBlock && isPermissionNotNeeded) {
                            modelScope.launch { feeSelectorReloadTrigger.triggerUpdate() }
                        } else {
                            shouldUpdateFeeBlock = true
                        }
                    } else {
                        feeSelectorRepository.state.value =
                            FeeSelectorUM.Error(GetFeeError.UnknownError, isHidden = true)
                        TangemLogger.e("Accidentally empty quotes list")
                    }
                }.saveIn(quoteResultJob)
            },
            onError = ::handleQuotesLoadingError,
        )
    }

    /**
     * The general error replaces every notification, the regional restriction among them, so the guard
     * behind [updateGeoRestrictionNotificationState] has to re-arm: a restriction that comes back after
     * the error is a new appearance rather than a repeat of the reported one.
     *
     * [updatePermissionNotificationState]'s guard has the same gap and is knowingly left armed: re-arming
     * it would change how often the permission notice is reported.
     */
    @VisibleForTesting
    fun handleQuotesLoadingError(error: Throwable) {
        TangemLogger.e("Error when loading quotes", error)
        performanceTracker.onLoadingFinished(hasError = true)
        feeSelectorRepository.state.value = FeeSelectorUM.Error(GetFeeError.UnknownError, isHidden = true)
        uiState = stateBuilder.addNotification(uiState, null) { startLoadingQuotesFromLastState() }
        lastGeoRestrictionTokens = null
        lastNotEnoughFeeTokens = null
        lowSlippageNoticeAnalytics.reset()
    }

    private suspend fun setupLoadedState(
        provider: SwapProvider,
        state: SwapState,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ) {
        when (state) {
            is SwapState.QuotesLoadedState -> {
                resetCustomSlippageIfNotApplied(state.slippage)
                setupQuotesLoadedUiState(provider, state)
                sendAnalyticsForNotifications(provider, fromSwapCurrencyStatus.status, toSwapCurrencyStatus.status)
                updatePermissionNotificationState(state)
                updateGeoRestrictionNotificationState(state)
                updateNotEnoughFeeNotificationState(state)
                lowSlippageNoticeAnalytics.onQuotesLoaded(
                    state = state,
                    notifications = uiState.notifications,
                    customSlippage = dataState.slippage.customOrNull,
                )
            }
            is SwapState.Transfer -> Unit
            is SwapState.EmptyAmountState -> {
                setupEmptyAmountUiState(state, fromSwapCurrencyStatus)
                resetNoticeAnalyticsGuards()
            }
            is SwapState.SwapError -> {
                setupErrorUiState(provider, state)
                resetNoticeAnalyticsGuards()
            }
        }
    }

    private suspend fun setupQuotesLoadedUiState(provider: SwapProvider, state: SwapState.QuotesLoadedState) {
        val loadedStates = dataState.getLastLoadedSuccessStates()
        val additionalBadge = SwapProviderResolver.resolveBadge(
            provider = provider,
            needApplyFCARestrictions = userCountry.needApplyFCARestrictions(),
            states = loadedStates,
            state = state,
        )
        val swapFee = getSelectedSwapFee()
        uiState = stateBuilder.createQuotesLoadedState(
            uiStateHolder = uiState,
            quoteModel = state,
            feeCryptoCurrencyStatus = dataState.feePaidCryptoCurrency,
            swapProvider = provider,
            additionalBadge = additionalBadge,
            swapFee = swapFee,
            feeError = feeSelectorRepository.state.value as? FeeSelectorUM.Error,
            isHighNetworkFee = isHighNetworkFee(swapFee),
            isFeeCurrencyInStack = isFeeCurrencyInStack(state, dataState.feePaidCryptoCurrency),
            slippage = dataState.slippage,
            defaultSlippage = dataState.defaultSlippage(provider),
            enteredAmount = dataState.amount?.parseBigDecimalOrNull(),
        )
    }

    private suspend fun isFeeCurrencyInStack(
        quoteModel: SwapState.QuotesLoadedState,
        feeCryptoCurrencyStatus: CryptoCurrencyStatus?,
    ): Boolean {
        val feeCurrency = feeCryptoCurrencyStatus?.currency ?: return false
        val userWalletId = quoteModel.fromTokenInfo.swapCurrencyStatus.userWalletId
        return router.contains(TokenDetailsFeatureEntry(userWalletId = userWalletId, currency = feeCurrency))
    }

    private suspend fun isHighNetworkFee(swapFee: SwapFee?): Boolean {
        swapFee ?: return false
        val totalFeeAmount = swapFee.fee.amount.value ?: return false
        // SwapFeeFactory folds otherNativeFee into fee.amount ONLY for native-coin fees. Recover the
        // gas-only value by subtracting it back in exactly that case; for token-denominated (gasless)
        // fees the bridge fee is not folded. Mirrors the guard
        // in SwapFeeFactory.foldNativeFee; relevant once DEX gasless supports non-zero native amounts.
        val gasFeeAmount = if (swapFee.selectedFeeToken.currency is CryptoCurrency.Coin) {
            totalFeeAmount - swapFee.otherNativeFee
        } else {
            totalFeeAmount
        }
        return isHighNetworkFeeUseCase(swapFee.selectedFeeToken.currency, gasFeeAmount)
    }

    private fun sendAnalyticsForNotifications(
        provider: SwapProvider,
        fromToken: CryptoCurrencyStatus,
        toToken: CryptoCurrencyStatus?,
    ) {
        if (toToken != null && uiState.notifications.any { it is SwapNotificationUM.Warning.HighPriceImpact }) {
            analyticsEventHandler.send(
                SwapEvents.HighPriceImpact(
                    sendToken = fromToken.currency.symbol,
                    receiveToken = toToken.currency.symbol,
                    sendBlockchain = fromToken.currency.network.name,
                    receiveBlockchain = toToken.currency.network.name,
                    providerName = provider.name,
                ),
            )
        }
        if (toToken != null && uiState.notifications.any { it is SwapNotificationUM.Warning.TradeTooHigh }) {
            analyticsEventHandler.send(
                SwapEvents.TradeTooLarge(
                    sendToken = fromToken.currency.symbol,
                    receiveToken = toToken.currency.symbol,
                    sendBlockchain = fromToken.currency.network.name,
                    receiveBlockchain = toToken.currency.network.name,
                    providerName = provider.name,
                ),
            )
        }
    }

    private fun updatePermissionNotificationState(state: SwapState.QuotesLoadedState) {
        val fromCryptoCurrencyStatus = state.fromTokenInfo.swapCurrencyStatus
        val toCryptoCurrencyStatus = state.toTokenInfo.swapCurrencyStatus
        val fromTokenId = fromCryptoCurrencyStatus.currency.id.value
        val toTokenId = toCryptoCurrencyStatus.currency.id.value
        val currentTokenPair = Pair(fromTokenId, toTokenId)

        when {
            uiState.notifications.none { it is SwapNotificationUM.Info.PermissionNeeded } -> {
                lastPermissionNotificationTokens = null
            }
            lastPermissionNotificationTokens != currentTokenPair -> {
                sendNoticePermissionNeededEvent()
                lastPermissionNotificationTokens = currentTokenPair
            }
        }
    }

    @VisibleForTesting
    fun updateGeoRestrictionNotificationState(state: SwapState.QuotesLoadedState) {
        val fromCurrency = state.fromTokenInfo.swapCurrencyStatus.currency
        val toCurrency = state.toTokenInfo.swapCurrencyStatus.currency
        val currentTokenPair = Pair(fromCurrency.id.value, toCurrency.id.value)

        when {
            uiState.notifications.none { it is SwapNotificationUM.Error.RegionalRestriction } -> {
                lastGeoRestrictionTokens = null
            }
            lastGeoRestrictionTokens != currentTokenPair -> {
                analyticsEventHandler.send(
                    SwapEvents.NoticeGeoRestriction(
                        sendToken = fromCurrency.symbol,
                        receiveToken = toCurrency.symbol,
                        sendBlockchain = fromCurrency.network.name,
                        receiveBlockchain = toCurrency.network.name,
                    ),
                )
                lastGeoRestrictionTokens = currentTokenPair
            }
        }
    }

    @VisibleForTesting
    fun updateNotEnoughFeeNotificationState(state: SwapState.QuotesLoadedState) {
        val fromStatus = state.fromTokenInfo.swapCurrencyStatus.status
        val fromCurrency = fromStatus.currency
        val toCurrency = state.toTokenInfo.swapCurrencyStatus.currency
        val currentTokenPair = Pair(fromCurrency.id.value, toCurrency.id.value)

        when {
            uiState.notifications.none { it is SwapNotificationUM.Error.UnableToCoverFeeWarning } -> {
                lastNotEnoughFeeTokens = null
            }
            lastNotEnoughFeeTokens != currentTokenPair -> {
                analyticsEventHandler.send(
                    SwapEvents.NoticeNotEnoughFee(
                        token = fromCurrency.symbol,
                        blockchain = fromCurrency.network.name,
                        balance = AnalyticsParam.TokenBalanceState.fromAmount(fromStatus.value.amount),
                    ),
                )
                lastNotEnoughFeeTokens = currentTokenPair
            }
        }
    }

    @VisibleForTesting
    fun setupBlankAmountUiState(fromSwapCurrencyStatus: SwapCurrencyStatus) {
        uiState = stateBuilder.createQuotesEmptyAmountState(
            uiStateHolder = uiState,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            emptyAmountState = SwapState.EmptyAmountState(
                zeroAmountEquivalent = stringReference(
                    BigDecimal.ZERO.format {
                        fiat(
                            fiatCurrencyCode = selectedAppCurrencyFlow.value.code,
                            fiatCurrencySymbol = selectedAppCurrencyFlow.value.symbol,
                        )
                    },
                ),
            ),
        )
        resetNoticeAnalyticsGuards()
    }

    private fun resetNoticeAnalyticsGuards() {
        lastPermissionNotificationTokens = null
        lastGeoRestrictionTokens = null
        lastNotEnoughFeeTokens = null
        lowSlippageNoticeAnalytics.reset()
    }

    private fun setupEmptyAmountUiState(
        state: SwapState.EmptyAmountState,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
    ) {
        uiState = stateBuilder.createQuotesEmptyAmountState(
            uiStateHolder = uiState,
            emptyAmountState = state,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
        )
        dataState = dataState.copy(amount = "0")
    }

    private fun setupErrorUiState(provider: SwapProvider, state: SwapState.SwapError) {
        singleTaskScheduler.cancelTask()
        val loadedStates = dataState.getLastLoadedSuccessStates()
        val additionalBadge = SwapProviderResolver.resolveBadge(
            provider = provider,
            needApplyFCARestrictions = userCountry.needApplyFCARestrictions(),
            states = loadedStates,
            state = state,
        )
        uiState = stateBuilder.createQuotesErrorState(
            uiStateHolder = uiState,
            swapProvider = provider,
            fromToken = state.fromTokenInfo,
            toSwapCurrencyStatus = dataState.toSwapCurrencyStatus,
            expressDataError = state.error,
            balanceStatus = state.balanceStatus,
            additionalBadge = additionalBadge,
            swapFee = getSelectedSwapFee(),
        )
        sendErrorAnalyticsEvent(state.error, provider)
    }

    private fun sendErrorAnalyticsEvent(error: ExpressDataError, provider: SwapProvider) {
        val fromCryptoCurrency = dataState.fromSwapCurrencyStatus?.currency?.let { currency ->
            "${currency.network.rawId}:${currency.symbol}"
        }
        val toCryptoCurrency = dataState.toSwapCurrencyStatus?.currency?.let { currency ->
            "${currency.network.rawId}:${currency.symbol}"
        }
        analyticsErrorEventHandler.sendErrorEvent(
            SwapEvents.NoticeProviderError(
                sendToken = fromCryptoCurrency.orEmpty(),
                receiveToken = toCryptoCurrency.orEmpty(),
                provider = provider,
                errorCode = error.code,
                errorMessage = error.message,
            ),
        )
    }

    /**
     * Resolves the provider requested via the swap deeplink among the loaded providers.
     * Returns null when no provider was requested or none matches.
     */
    internal fun resolveDeeplinkProvider(pendingId: String?, providers: Collection<SwapProvider>): SwapProvider? {
        return pendingId?.let { id ->
            providers.firstOrNull { it.providerId.equals(id, ignoreCase = true) }
        }
    }

    /**
     * Overrides the auto-selected provider with the deeplink-requested one on the first non-empty
     * quotes load. Applied once (then cleared); if the requested provider is absent, or present but
     * not in a usable [SwapState.QuotesLoadedState] (e.g. it errored), keeps the auto-selected
     * default rather than surfacing that provider's error. Subsequent refreshes keep the deeplink
     * provider via [selectProvider].
     */
    internal fun applyDeeplinkProviderOverride(
        selected: Pair<SwapProvider, SwapState>,
        loadedStates: Map<SwapProvider, SwapState>,
    ): Pair<SwapProvider, SwapState> {
        val hasNonEmpty = loadedStates.values.any { it !is SwapState.EmptyAmountState }
        if (!hasNonEmpty) return selected
        // Only override to a provider that actually produced usable quotes; a requested-but-errored
        // provider keeps the auto-selected default rather than surfacing its error. One-shot regardless.
        val override = resolveDeeplinkProvider(pendingDeeplinkProviderId, loadedStates.keys)
            ?.takeIf { loadedStates[it] is SwapState.QuotesLoadedState }
        pendingDeeplinkProviderId = null
        if (override == null) return selected
        dataState = dataState.copy(selectedProvider = override)
        return override to (loadedStates[override] ?: selected.second)
    }

    /**
     * Re-applies the approval types the user picked ([SwapProcessDataState.selectedApproveTypes]) to
     * freshly loaded quotes.
     */
    internal fun Map<SwapProvider, SwapState>.withRememberedApproveTypes(): Map<SwapProvider, SwapState> {
        val rememberedTypes = dataState.selectedApproveTypes
        if (rememberedTypes.isEmpty()) return this

        return mapValues { (_, state) ->
            val permission = (state as? SwapState.QuotesLoadedState)?.permissionState
            if (permission !is PermissionDataState.PermissionSettings) return@mapValues state

            val remembered = rememberedTypes[permission.spenderAddress]
            if (remembered == null || remembered == permission.type) {
                state
            } else {
                state.copy(permissionState = permission.copy(type = remembered))
            }
        }
    }

    /** A tick that quoted only some providers keeps the others' last states, so the provider list stays whole. */
    private fun Map<SwapProvider, SwapState>.withLastStatesOf(
        providers: List<SwapProvider>,
    ): Map<SwapProvider, SwapState> {
        if (keys.containsAll(providers)) return this
        return dataState.lastLoadedSwapStates.filterKeys { it in providers } + this
    }

    private fun updateLoadedQuotes(state: Map<SwapProvider, SwapState>): Pair<SwapProvider, SwapState> {
        val nonEmptyStates = state.filter { entry -> entry.value !is SwapState.EmptyAmountState }
        val selectedSwapProvider = if (nonEmptyStates.isNotEmpty()) {
            selectProvider(state)
        } else {
            null
        }
        dataState = dataState.copy(
            selectedProvider = selectedSwapProvider,
            lastLoadedSwapStates = state,
        )
        if (selectedSwapProvider != null) {
            return nonEmptyStates.entries.first { entry -> entry.key == selectedSwapProvider }.toPair()
        }
        return state.entries.first().toPair()
    }

    private fun selectProvider(state: Map<SwapProvider, SwapState>): SwapProvider {
        val consideredProviders = state.consideredProvidersStates()

        return if (consideredProviders.isNotEmpty()) {
            val successLoadedData = consideredProviders.getLastLoadedSuccessStates()
            val bestQuotesProvider = SwapProviderResolver.findBest(states = successLoadedData)
            val currentSelected = dataState.selectedProvider
            if (currentSelected != null && consideredProviders.keys.contains(currentSelected)) {
                // logic for always choose best if already selected provider
                if (isAmountChangedByUser) {
                    isAmountChangedByUser = false
                    bestQuotesProvider ?: currentSelected
                } else {
                    currentSelected
                }
            } else {
                val recommendedProvider = SwapProviderResolver.preferAvailable(successLoadedData)
                    .keys.firstOrNull { it.isRecommended }
                triggerPromoProviderEvent(recommendedProvider, bestQuotesProvider)

                val fallbackProvider = if (swapFeatureToggles.isMaxFeeCoverageEnabled) {
                    SwapProviderResolver.fallback(consideredProviders)
                } else {
                    SwapProviderResolver.preferAvailable(consideredProviders).keys.first()
                }
                if (isAmountChangedByUser) {
                    isAmountChangedByUser = false
                    recommendedProvider ?: bestQuotesProvider ?: fallbackProvider
                } else {
                    recommendedProvider ?: fallbackProvider
                }
            }
        } else {
            state.keys.first()
        }
    }

    private fun onSwapClick() {
        val receivingUserWallet = dataState.toSwapCurrencyStatus?.userWallet
        if (receivingUserWallet == null) {
            performSwap()
            return
        }

        backupErrorWarningSender.forWallet(
            scope = modelScope,
            userWallet = receivingUserWallet,
            onProceed = ::performSwap,
        )
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun performSwap() {
        singleTaskScheduler.cancelTask()
        uiState = stateBuilder.createSwapInProgressState(uiState)
        val provider = dataState.selectedProvider
        if (provider == null) {
            TangemLogger.e("Selected provider is null")
            return
        }
        val lastLoadedQuotesState = dataState.lastLoadedSwapStates[provider] as? SwapState.QuotesLoadedState
        if (lastLoadedQuotesState == null) {
            TangemLogger.e("Last loaded quotes state is null")
            return
        }
        val fromSwapCurrencyStatus = requireNotNull(dataState.fromSwapCurrencyStatus)
        val toSwapCurrencyStatus = requireNotNull(dataState.toSwapCurrencyStatus)
        val swapFee = getSelectedSwapFee()
        val isTangemPayWithdrawal = isTangemPayWithdrawal()

        if (swapFee == null && !isTangemPayWithdrawal && !isCollectiblesWithdrawal(fromSwapCurrencyStatus)) {
            TangemLogger.e("onSwapClick: fee is null and isTangemPayWithdrawal is $isTangemPayWithdrawal")
            showAlert(resourceReference(R.string.swapping_fee_estimation_error_text))
            modelScope.launch {
                delay(SWAP_IN_PROGRESS_DELAY)
                startLoadingQuotesFromLastState()
            }
            return
        }
        modelScope.launch(dispatchers.main) {
            val toRequirement = swapInteractor.getUnfulfilledReceiveRequirement(toSwapCurrencyStatus)
            if (toRequirement != null) {
                handleDestinationRequirementBlocked(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    requirement = toRequirement,
                )
                return@launch
            }
            runCatching(dispatchers.io) {
                swapInteractor.onSwap(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    swapProvider = provider,
                    swapData = lastLoadedQuotesState.swapDataModel,
                    amountToSwap = requireNotNull(dataState.requestAmount),
                    balanceStatus = lastLoadedQuotesState.preparedSwapConfigState.balanceStatus,
                    fee = swapFee,
                    expressOperationType = ExpressOperationType.SWAP,
                    isTangemPayWithdrawal = isTangemPayWithdrawal,
                    integratedApproval = lastLoadedQuotesState.integratedApprovalData,
                    customSlippage = dataState.slippage.customOrNull,
                    quoteDefaultSlippages = dataState.currentQuoteDefaultSlippages,
                    intentId = params.intentId,
                )
            }.onSuccess { swapTransactionState ->
                when (swapTransactionState) {
                    is SwapTransactionState.TxSent -> {
                        TangemLogger.i("onSwapClick: onSuccess: txHash: $swapTransactionState", shouldSanitize = false)
                        if (swapFee == null) {
                            TangemLogger.e("onSwapClick: onSuccess: fee is null after swap")
                            showAlert(resourceReference(R.string.swapping_fee_estimation_error_text))
                            return@onSuccess
                        }
                        val dexTransaction =
                            lastLoadedQuotesState.swapDataModel?.transaction as? ExpressTransactionModel.DEX
                        flowAnalyticsTracker.onSwapSent(
                            providerType = provider.type.name,
                            providerId = provider.providerId,
                            network = fromSwapCurrencyStatus.currency.network.rawId,
                            feeToken = swapFee.selectedFeeToken.currency.toFeeTokenKind(),
                            expressGas = dexTransaction?.gas,
                            sentGas = (swapFee.fee as? Fee.Ethereum)?.gasLimit,
                        )
                        sendTransactionSentEvent(
                            fromToken = fromSwapCurrencyStatus.currency,
                            feeType = AnalyticsParam.FeeType.fromString(swapFee.feeBucket.toAnalyticsName()),
                            feeCryptoCurrency = dataState.feePaidCryptoCurrency,
                            isTransfer = false,
                            isFeeSponsored = swapFee.isSponsored,
                        )
                        val url = getExplorerTransactionUrlUseCase(
                            txHash = swapTransactionState.txHash,
                            currency = fromSwapCurrencyStatus.currency,
                        ).getOrElse {
                            TangemLogger.i("tx hash explore not supported")
                            ""
                        }

                        updateWalletBalance()
                        uiState = stateBuilder.createSuccessState(
                            uiState = uiState,
                            swapTransactionState = swapTransactionState,
                            dataState = dataState,
                            txUrl = url,
                            swapFee = swapFee,
                            isFeeSponsored = swapFee.isSponsored,
                            onExploreClick = {
                                if (swapTransactionState.txHash.isNotEmpty()) {
                                    urlOpener.openUrl(url)
                                }
                                analyticsEventHandler.send(
                                    event = SwapEvents.ButtonExplore(fromSwapCurrencyStatus.currency.symbol),
                                )
                            },
                            onStatusClick = {
                                val txExternalUrl = swapTransactionState.txExternalUrl
                                if (!txExternalUrl.isNullOrBlank()) {
                                    urlOpener.openUrl(txExternalUrl)
                                    analyticsEventHandler.send(
                                        event = SwapEvents.ButtonStatus(fromSwapCurrencyStatus.currency.symbol),
                                    )
                                }
                            },
                        )
                        sendSwapInProgressEvent()
                        openPredictionFundingWindow()
                        lastLoadedQuotesState.swapDataModel?.transaction?.txId?.let { txId ->
                            notifySwapExecuted(userWalletId = fromSwapCurrencyStatus.userWalletId, txId = txId)
                        }

                        router.replaceAll(SwapRoute.Success)
                    }
                    SwapTransactionState.DemoMode -> {
                        showDemoModeAlert()
                    }
                    is SwapTransactionState.Error -> {
                        TangemLogger.e(
                            messageString = "onSwapClick: swap transaction error: $swapTransactionState",
                            shouldSanitize = false,
                        )
                        hideProviderIfRejected(provider = provider, error = swapTransactionState)
                        startLoadingQuotesFromLastState()
                        showTransactionErrorAlert(
                            error = swapTransactionState,
                            isSwapAttemptAlert = true,
                            providerName = provider.name,
                            amountCurrency = fromSwapCurrencyStatus.currency,
                            onDismiss = { refreshBalanceIfMaybeSent(swapTransactionState) },
                        )
                    }
                    is SwapTransactionState.TangemPayWithdrawalData -> {
                        processTangemPayWithdrawal(
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            swapTransactionState = swapTransactionState,
                        )
                    }
                    is SwapTransactionState.CollectiblesWithdrawalData -> {
                        swapFromCollectiblesVault(
                            provider = provider,
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            toSwapCurrencyStatus = toSwapCurrencyStatus,
                            swapTransactionState = swapTransactionState,
                        )
                    }
                }
            }.onFailure { error ->
                TangemLogger.e("Error", error)
                startLoadingQuotesFromLastState()
                showAlert()
            }
        }
    }

    private fun onTransferClick() {
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
        val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus
        analyticsEventHandler.send(
            event = SwapEvents.ButtonTransferClicked(
                fromCurrency = fromSwapCurrencyStatus?.currency,
                toCurrency = toSwapCurrencyStatus?.currency,
            ),
        )
        val fee = (feeSelectorRepository.state.value as? FeeSelectorUM.Content)?.selectedFeeItem?.fee
        if (fromSwapCurrencyStatus == null || toSwapCurrencyStatus == null) {
            TangemLogger.e("onTransferClick: missing currency status, aborting")
            showAlert()
            return
        }
        val transferState = dataState.currentTransferState ?: return
        uiState = swapTransferStateBuilder.createTransferInProgressState(uiState)
        modelScope.launch(dispatchers.main) {
            when {
                isPredictionWithdrawFlow -> withdrawPredictionCollateral(
                    amount = transferState.sendingAmount,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                )
                isCollectiblesWithdrawFlow -> transferFromCollectiblesVault(
                    amount = transferState.sendingAmount,
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                )
                isTangemPayWithdrawal() -> withdrawTangemPay(
                    transferState = transferState,
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                )
                fee != null -> sendTransfer(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    transferState = transferState,
                    fee = fee,
                )
                else -> {
                    TangemLogger.e("onTransferClick: Illegal state, aborting")
                    showAlert()
                }
            }
        }
    }

    private suspend fun transferFromCollectiblesVault(
        amount: BigDecimal,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ) {
        val networkAddress = toSwapCurrencyStatus.status.value.networkAddress
        val recipientAddress = networkAddress?.defaultAddress?.value
        val vaultToken = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token

        if (recipientAddress == null || vaultToken == null) {
            TangemLogger.e("onTransferClick: collectibles withdrawal recipient or vault token is unavailable")
            startLoadingQuotesFromLastState()
            showAlert()
            return
        }

        withdrawFromCollectiblesVaultUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            token = vaultToken,
            recipientAddress = recipientAddress,
            amount = amount,
        ).fold(
            ifLeft = { error ->
                TangemLogger.e("onTransferClick: collectibles withdrawal failed: $error")
                if (error is CollectiblesAccountError.MaybeSent) updateWalletBalance()
                startLoadingQuotesFromLastState()
                CollectiblesTransferErrorConverter(onDismiss = {})
                    .convert(error)
                    ?.let(messageSender::send)
            },
            ifRight = { txHash -> showCollectiblesTransferSent(txHash, fromSwapCurrencyStatus) },
        )
    }

    private fun isCollectiblesWithdrawal(fromSwapCurrencyStatus: SwapCurrencyStatus): Boolean {
        return fromSwapCurrencyStatus.account is Account.Collectibles
    }

    private suspend fun swapFromCollectiblesVault(
        provider: SwapProvider,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        swapTransactionState: SwapTransactionState.CollectiblesWithdrawalData,
    ) {
        val vaultToken = fromSwapCurrencyStatus.currency as? CryptoCurrency.Token

        if (vaultToken == null) {
            TangemLogger.e("onSwapClick: collectibles withdrawal vault token is unavailable")
            startLoadingQuotesFromLastState()
            showAlert()
            return
        }

        withdrawFromCollectiblesVaultUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            token = vaultToken,
            recipientAddress = swapTransactionState.cexTransaction.txTo,
            amount = swapTransactionState.amount.value,
        ).fold(
            ifLeft = { error ->
                TangemLogger.e("onSwapClick: collectibles withdrawal swap failed: $error")
                if (error is CollectiblesAccountError.MaybeSent) updateWalletBalance()
                startLoadingQuotesFromLastState()
                CollectiblesSwapErrorConverter.convert(error)?.let { swapError ->
                    showTransactionErrorAlert(
                        error = swapError,
                        isSwapAttemptAlert = true,
                        providerName = provider.name,
                        amountCurrency = fromSwapCurrencyStatus.currency,
                    )
                }
            },
            ifRight = { txHash ->
                onCollectiblesSwapSent(
                    provider = provider,
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    swapTransactionState = swapTransactionState,
                    txHash = txHash,
                )
            },
        )
    }

    private suspend fun onCollectiblesSwapSent(
        provider: SwapProvider,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        swapTransactionState: SwapTransactionState.CollectiblesWithdrawalData,
        txHash: String,
    ) {
        val cexTransaction = swapTransactionState.cexTransaction
        val txUrl = cexTransaction.externalTxUrl

        swapInteractor.notifyExchangeSent(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            cexTransaction = cexTransaction,
            txHash = txHash,
        ).onLeft { error -> TangemLogger.e("onSwapClick: exchangeSent failed: $error") }

        swapInteractor.storeSwapTransaction(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            amount = swapTransactionState.amount,
            swapProvider = provider,
            swapDataModel = swapTransactionState.swapData,
            txExternalUrl = txUrl,
            timestamp = System.currentTimeMillis(),
            txExternalId = cexTransaction.externalTxId,
            averageDuration = null,
        )

        updateWalletBalance()

        uiState = stateBuilder.createCollectiblesWithdrawalSuccessState(
            uiState = uiState,
            swapTransactionState = swapTransactionState,
            dataState = dataState,
            txUrl = txUrl,
            onExploreClick = { urlOpener.openUrl(txUrl) },
        )

        notifySwapExecuted(fromSwapCurrencyStatus.userWalletId, cexTransaction.txId)
        router.replaceAll(SwapRoute.Success)
    }

    private fun showCollectiblesTransferSent(txHash: String, fromSwapCurrencyStatus: SwapCurrencyStatus) {
        val txUrl = getExplorerTransactionUrlUseCase(
            txHash = txHash,
            currency = fromSwapCurrencyStatus.currency,
        ).getOrElse {
            TangemLogger.i("onTransferClick: tx hash explore not supported")
            ""
        }

        updateWalletBalance()

        uiState = swapTransferStateBuilder.createSuccessState(
            uiState = uiState,
            dataState = dataState,
            txUrl = txUrl,
            timestamp = System.currentTimeMillis(),
            fee = null,
            onExplorerClick = { if (txUrl.isNotEmpty()) urlOpener.openUrl(txUrl) },
            onShareClick = { if (txUrl.isNotEmpty()) shareManager.shareText(txUrl) },
        )

        router.replaceAll(SwapRoute.Success)
    }

    private suspend fun withdrawPredictionCollateral(amount: BigDecimal, toSwapCurrencyStatus: SwapCurrencyStatus) {
        val withdrawalParams = predictionWithdrawalParams(amount, toSwapCurrencyStatus)
        if (withdrawalParams == null) {
            TangemLogger.e("onTransferClick: prediction withdrawal params are unavailable")
            startLoadingQuotesFromLastState()
            showAlert()
            return
        }
        submitPredictionWithdrawalInteractor.prepare(withdrawalParams)
            .flatMap { prepared -> confirmPredictionWithdrawal(prepared) }
            .fold(
                ifLeft = { failure -> handlePredictionWithdrawalFailure(failure) },
                ifRight = { showPredictionWithdrawalSent() },
            )
    }

    private suspend fun confirmPredictionWithdrawal(
        prepared: PreparedPredictionWithdrawal,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> {
        val confirmed = submitPredictionWithdrawalInteractor.confirm(prepared)
        if (!confirmed.isRefusedAsUnlinked()) return confirmed

        val result = resendPredictionWithdrawalOnceLinked(
            userWalletId = prepared.userWalletId,
            walletId = prepared.walletId,
            refused = confirmed,
            followsRefusal = true,
        )
        if (result.isRefusedAsUnlinked()) {
            submitPredictionWithdrawalInteractor.discardUnsent(prepared)
                .onLeft { TangemLogger.e("onTransferClick: the unlinked withdrawal was not discarded: $it") }
        }
        return result
    }

    private suspend fun resendUnacknowledgedPredictionWithdrawal():
        Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> {
        val userWalletId = params.userWalletId
        val walletId = userWalletId.stringValue
        val resent = submitPredictionWithdrawalInteractor.resendUnacknowledged(
            userWalletId = userWalletId,
            walletId = walletId,
        )
        return resendPredictionWithdrawalOnceLinked(
            userWalletId = userWalletId,
            walletId = walletId,
            refused = resent,
            followsRefusal = false,
        )
    }

    private suspend fun resendPredictionWithdrawalOnceLinked(
        userWalletId: UserWalletId,
        walletId: String,
        refused: Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt>,
        followsRefusal: Boolean,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> {
        if (!refused.isRefusedAsUnlinked() || !polymarketWalletRelinker.relink(userWalletId)) return refused

        return submitPredictionWithdrawalInteractor.resend(
            userWalletId = userWalletId,
            walletId = walletId,
            followsRefusal = followsRefusal,
        )
            .also { resent -> if (resent.isRefusedAsUnlinked()) polymarketWalletRelinker.stopAsking(userWalletId) }
    }

    private fun Either<PredictionWithdrawalFailure, *>.isRefusedAsUnlinked(): Boolean =
        leftOrNull() == PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized)

    private fun PredictionWithdrawalFailure.isAnotherWithdrawalInFlight(): Boolean =
        (this as? PredictionWithdrawalFailure.Rejected)?.error is PredictionWithdrawError.NonceTaken

    private fun showAnotherPredictionWithdrawalInFlight() {
        TangemLogger.i("onTransferClick: another prediction withdrawal holds the nonce")
        startLoadingQuotesFromLastState()
        showAlert(resourceReference(R.string.prediction_withdraw_in_progress_message))
    }

    private fun trackPredictionWithdrawalInFlight() {
        predictionWithdrawalTracker.track(params.userWalletId)
        startLoadingQuotesFromLastState()
        showAlert(resourceReference(R.string.prediction_withdraw_in_progress_message))
    }

    private fun showPredictionWithdrawalSent() {
        predictionWithdrawalTracker.track(params.userWalletId)
        uiState = swapTransferStateBuilder.createPredictionWithdrawalSentState(uiState = uiState, dataState = dataState)
        router.replaceAll(SwapRoute.Success)
    }

    private suspend fun predictionWithdrawalParams(
        amount: BigDecimal,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ): SubmitPredictionWithdrawalInteractor.Params? {
        val addresses = derivePolymarketAddressesUseCase.stored(params.userWalletId) ?: return null
        val destination = predictionWithdrawDestination(toSwapCurrencyStatus.currency.id) ?: return null
        val recipientAddress = toSwapCurrencyStatus.status.value.networkAddress
            ?.defaultAddress
            ?.value
            ?: return null
        return SubmitPredictionWithdrawalInteractor.Params(
            userWalletId = params.userWalletId,
            walletId = params.userWalletId.stringValue,
            ownerAddress = addresses.ownerAddress,
            depositWalletAddress = addresses.depositWalletAddress,
            amount = amount,
            toChainId = destination.chainId,
            toTokenAddress = destination.tokenAddress,
            recipientAddress = recipientAddress,
        )
    }

    private suspend fun handlePredictionWithdrawalFailure(failure: PredictionWithdrawalFailure) {
        if (failure.isAnotherWithdrawalInFlight()) {
            showAnotherPredictionWithdrawalInFlight()
            return
        }
        when (failure) {
            PredictionWithdrawalFailure.Unconfirmed -> {
                TangemLogger.i("onTransferClick: the resent prediction withdrawal is unconfirmed, tracking it")
                trackPredictionWithdrawalInFlight()
            }
            PredictionWithdrawalFailure.AlreadyInFlight -> {
                TangemLogger.i("onTransferClick: a prediction withdrawal is already in flight, tracking it")
                val resent = resendUnacknowledgedPredictionWithdrawal()
                if (resent.leftOrNull()?.isAnotherWithdrawalInFlight() == true) {
                    showAnotherPredictionWithdrawalInFlight()
                    return
                }
                val refusal = (resent.leftOrNull() as? PredictionWithdrawalFailure.Rejected)?.error
                if (refusal?.recordedNothing() == true) {
                    TangemLogger.e("onTransferClick: the prediction withdrawal in flight was refused: $refusal")
                    startLoadingQuotesFromLastState()
                    showAlert()
                    return
                }
                resent.onLeft { notResent ->
                    if (notResent != PredictionWithdrawalFailure.NothingToResend) {
                        TangemLogger.e(
                            "onTransferClick: the prediction withdrawal in flight was not resent: $notResent",
                        )
                    }
                }
                trackPredictionWithdrawalInFlight()
            }
            is PredictionWithdrawalFailure.WalletBusy -> {
                startLoadingQuotesFromLastState()
                val message = if (failure.by == PolymarketDepositWalletLock.Busy.FAST_TRADING_CHANGE) {
                    R.string.prediction_session_key_wallet_busy
                } else {
                    R.string.prediction_session_key_toast_busy
                }
                showAlert(resourceReference(message))
            }
            is PredictionWithdrawalFailure.SigningFailed -> {
                if (failure.error == PolymarketSigningError.UserCancelled) {
                    TangemLogger.i("onTransferClick: prediction withdrawal signing failed: ${failure.error}")
                } else {
                    TangemLogger.e("onTransferClick: prediction withdrawal signing failed: ${failure.error}")
                }
                startLoadingQuotesFromLastState()
                if (failure.error != PolymarketSigningError.UserCancelled) showAlert()
            }
            PredictionWithdrawalFailure.NothingToResend,
            PredictionWithdrawalFailure.AmountRejected,
            PredictionWithdrawalFailure.CalldataMismatch,
            PredictionWithdrawalFailure.AddressUnavailable,
            PredictionWithdrawalFailure.NonceUnavailable,
            PredictionWithdrawalFailure.Expired,
            is PredictionWithdrawalFailure.Rejected,
            is PredictionWithdrawalFailure.PersistenceFailed,
            -> {
                TangemLogger.e("onTransferClick: prediction withdrawal failed: $failure")
                startLoadingQuotesFromLastState()
                showAlert()
            }
        }
    }

    private suspend fun withdrawTangemPay(
        transferState: SwapState.Transfer,
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ) {
        swapTransferInteractor.withdrawTangemPay(
            userWallet = transferState.userWallet,
            cryptoAmount = transferState.sendingAmount,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
        )
            .onLeft { error ->
                TangemLogger.e(
                    messageString = "onTransferClick: withdrawTangemPay failed: ${error.getAnalyticsDescription()}",
                )
                startLoadingQuotesFromLastState()
                showAlert()
            }
            .onRight { result ->
                when (result) {
                    WithdrawalResult.Cancelled -> startLoadingQuotesFromLastState()
                    WithdrawalResult.Success -> {
                        recordTokenTransfer(fromSwapCurrencyStatus, toSwapCurrencyStatus)
                        updateTransferModeTangemPayState()
                    }
                }
            }
    }

    private fun updateTransferModeTangemPayState() {
        sendTransferInProgressEvent(isTangemPay = true)
        uiState = swapTransferStateBuilder.createTangemPayWithdrawalSuccessState(
            uiState = uiState,
            dataState = dataState,
            fee = getSelectedSwapFee()?.fee,
            onExploreClick = {
                val txUrl = uiState.successState?.txUrl.orEmpty()
                if (txUrl.isNotEmpty()) {
                    urlOpener.openUrl(txUrl)
                }
            },
            onShareClick = {
                val txUrl = uiState.successState?.txUrl.orEmpty()
                if (txUrl.isNotEmpty()) {
                    shareManager.shareText(txUrl)
                }
            },
        )
        router.replaceAll(SwapRoute.Success)
    }

    private suspend fun sendTransfer(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        transferState: SwapState.Transfer,
        fee: Fee,
    ) {
        swapTransferInteractor.sendTransfer(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            sendingAmount = transferState.sendingAmount,
            fee = fee,
            transactionFeeResult = requireNotNull(getSelectedSwapFee()?.transactionFeeResult) {
                "It should be not null at this stage"
            },
        ).fold(
            ifLeft = { error ->
                TangemLogger.e("onTransferClick: transfer failed: ${error.getAnalyticsDescription()}")
                startLoadingQuotesFromLastState()
                showAlert()
            },
            ifRight = { txHash ->
                val txUrl = getExplorerTransactionUrlUseCase(
                    txHash = txHash,
                    currency = fromSwapCurrencyStatus.currency,
                ).getOrElse {
                    TangemLogger.i("onTransferClick: tx hash explore not supported")
                    ""
                }
                sendTransactionSentEvent(
                    fromToken = fromSwapCurrencyStatus.currency,
                    feeType = (feeSelectorRepository.state.value as? FeeSelectorUM.Content)?.toAnalyticType()
                        ?: AnalyticsParam.FeeType.Normal,
                    feeCryptoCurrency = dataState.feePaidCryptoCurrency,
                    isTransfer = true,
                )
                updateWalletBalance()
                recordTokenTransfer(fromSwapCurrencyStatus, toSwapCurrencyStatus)
                sendTransferInProgressEvent(isTangemPay = false)
                uiState = swapTransferStateBuilder.createSuccessState(
                    uiState = uiState,
                    dataState = dataState,
                    txUrl = txUrl,
                    timestamp = System.currentTimeMillis(),
                    fee = getSelectedSwapFee()?.fee,
                    onExplorerClick = {
                        if (txUrl.isNotEmpty()) {
                            urlOpener.openUrl(txUrl)
                        }
                    },
                    onShareClick = {
                        if (txUrl.isNotEmpty()) {
                            shareManager.shareText(txUrl)
                        }
                    },
                )
                openPredictionFundingWindow()
                router.replaceAll(SwapRoute.Success)
            },
        )
    }

    private suspend fun recordTokenTransfer(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ) {
        recordTokenTransferFromSwapUseCase(
            fromUserWalletId = fromSwapCurrencyStatus.userWalletId,
            fromAccount = fromSwapCurrencyStatus.account,
            fromCurrency = fromSwapCurrencyStatus.currency,
            toUserWalletId = toSwapCurrencyStatus.userWalletId,
            toAccount = toSwapCurrencyStatus.account,
            toCurrency = toSwapCurrencyStatus.currency,
        )
    }

    private fun openPredictionFundingWindow() {
        if (isPredictionTopUpFlow) predictionFundingWindow.openForDeposit(params.userWalletId)
    }

    private fun sendTransferInProgressEvent(isTangemPay: Boolean) {
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
        val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus
        analyticsEventHandler.send(
            event = SwapEvents.TransferInProgressScreen(
                fromCurrency = fromSwapCurrencyStatus?.currency,
                toCurrency = toSwapCurrencyStatus?.currency,
                feeNetwork = getFeeToken().network,
                isTangemPay = isTangemPay,
            ),
        )
    }

    private suspend fun processTangemPayWithdrawal(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        swapTransactionState: SwapTransactionState.TangemPayWithdrawalData,
    ) {
        tangemPayWithdrawWithSwapUseCase(
            userWallet = fromSwapCurrencyStatus.userWallet,
            cryptoAmount = swapTransactionState.cryptoAmount,
            sourceCurrency = fromSwapCurrencyStatus.currency,
            receiverCexAddress = swapTransactionState.cexAddress,
            exchangeData = swapTransactionState.exchangeData,
        ).onLeft {
            startLoadingQuotesFromLastState()
            onTangemPayWithdrawalError(swapTransactionState.storeData.txExternalId)
        }.onRight { result: WithdrawalResult ->
            when (result) {
                WithdrawalResult.Cancelled -> {
                    startLoadingQuotesFromLastState()
                }
                WithdrawalResult.Success -> {
                    val txUrl = swapTransactionState.storeData.txExternalUrl
                    swapInteractor.storeSwapTransaction(
                        fromSwapCurrencyStatus = swapTransactionState.storeData.fromSwapCurrencyStatus,
                        toSwapCurrencyStatus = swapTransactionState.storeData.toSwapCurrencyStatus,
                        amount = swapTransactionState.storeData.amount,
                        swapProvider = swapTransactionState.storeData.swapProvider,
                        swapDataModel = swapTransactionState.storeData.swapDataModel,
                        txExternalUrl = txUrl,
                        timestamp = System.currentTimeMillis(),
                        txExternalId = swapTransactionState.storeData.txExternalId,
                        averageDuration = null,
                    )
                    uiState = stateBuilder.createTangemPayWithdrawalSuccessState(
                        uiState = uiState,
                        swapTransactionState = swapTransactionState,
                        dataState = dataState,
                        txUrl = txUrl.orEmpty(),
                        onExploreClick = { if (txUrl != null) urlOpener.openUrl(txUrl) },
                    )
                    notifySwapExecuted(
                        userWalletId = swapTransactionState.storeData.fromSwapCurrencyStatus.userWalletId,
                        txId = swapTransactionState.storeData.swapDataModel.transaction.txId,
                    )
                    router.replaceAll(SwapRoute.Success)
                }
            }
        }
    }

    private suspend fun sendSwapInProgressEvent() {
        val provider = dataState.selectedProvider ?: return
        val feeBucket = getSelectedSwapFee()?.feeBucket ?: FeeBucket.MARKET
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return
        val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus ?: return
        val fromDerivationIndex = fromSwapCurrencyStatus.account.derivationIndex?.value
        val toDerivationIndex = toSwapCurrencyStatus.account.derivationIndex?.value

        val feeToken = getFeeToken()
        val feeAssetType = if (feeToken is CryptoCurrency.Coin) {
            AnalyticsParam.FeeAssetType.Coin
        } else {
            AnalyticsParam.FeeAssetType.Token
        }
        analyticsEventHandler.send(
            SwapEvents.SwapInProgressScreen(
                provider = provider,
                commission = feeBucket,
                sendBlockchain = fromSwapCurrencyStatus.currency.network.name,
                receiveBlockchain = toSwapCurrencyStatus.currency.network.name,
                sendToken = fromSwapCurrencyStatus.currency.symbol,
                receiveToken = toSwapCurrencyStatus.currency.symbol,
                feeToken = feeToken.symbol,
                feeAssetType = feeAssetType,
                fromDerivationIndex = fromDerivationIndex,
                toDerivationIndex = toDerivationIndex,
                referralId = appsFlyerRepository.getConversionData()?.refcode,
            ),
        )
    }

    private fun predictionDepositStatusUpdates(depositStatus: SwapCurrencyStatus): Flow<CryptoCurrencyStatus> {
        val networkAddress = depositStatus.status.value.networkAddress
        val depositAddress = networkAddress?.defaultAddress?.value ?: return emptyFlow()

        return singleAccountStatusSupplier(SingleAccountStatusProducer.Params(depositStatus.account.accountId))
            .mapNotNull { accountStatus ->
                val predictionValue = (accountStatus as? AccountStatus.Prediction)?.value
                val active = predictionValue as? PredictionAccountStatusValue.Active ?: return@mapNotNull null

                active.depositStatus(currency = depositStatus.currency, address = depositAddress)
            }
    }

    private fun collectiblesVaultStatusUpdates(vaultStatus: SwapCurrencyStatus): Flow<CryptoCurrencyStatus> {
        return singleAccountStatusSupplier(SingleAccountStatusProducer.Params(vaultStatus.account.accountId))
            .mapNotNull { accountStatus -> (accountStatus as? AccountStatus.Collectibles)?.value?.cryptoCurrencyStatus }
    }

    private fun moneyAccountStatusUpdates(currencyStatus: SwapCurrencyStatus): Flow<CryptoCurrencyStatus> {
        return singleAccountStatusSupplier(SingleAccountStatusProducer.Params(currencyStatus.account.accountId))
            .mapNotNull { accountStatus ->
                val value = (accountStatus as? AccountStatus.Money)?.value
                (value as? MoneyAccountStatusValue.Account)?.cryptoCurrencyStatus
            }
    }

    private fun subscribeToCoinBalanceUpdates(swapCurrencyStatus: SwapCurrencyStatus, isFromCurrency: Boolean) {
        val swapCurrency = swapCurrencyStatus.currency

        when (swapCurrencyStatus.account) {
            is Account.Personal -> getAccountCurrencyStatusUseCase(
                userWalletId = swapCurrencyStatus.userWalletId,
                currency = swapCurrency,
            ).map { (_, status) -> status }
            is Account.Payment -> paymentAccountStatusSupplier(swapCurrencyStatus.userWalletId)
                .mapNotNull { accountStatus -> accountStatus.getCryptoCurrencyStatus(swapCurrency).getOrNull() }
            is Account.Money -> moneyAccountStatusUpdates(swapCurrencyStatus)
            is Account.Prediction -> predictionDepositStatusUpdates(swapCurrencyStatus)
            is Account.Collectibles -> collectiblesVaultStatusUpdates(swapCurrencyStatus)
            // A joint account isn't a swap source — spending from a Safe is a future co-signed operation
            is Account.Joint -> emptyFlow()
        }.distinctUntilChanged { old, new -> old.value.amount == new.value.amount } // Check only balance changes
            .onEach { currencyStatus ->

                when {
                    isFromCurrency && currencyStatus.currency.id == swapCurrency.id -> {
                        dataState = dataState.copy(
                            fromSwapCurrencyStatus = swapCurrencyStatus.copy(status = currencyStatus),
                        )
                    }
                    !isFromCurrency && currencyStatus.currency.id == swapCurrency.id -> {
                        dataState = dataState.copy(
                            toSwapCurrencyStatus = swapCurrencyStatus.copy(status = currencyStatus),
                        )
                    }
                    else -> Unit
                }

                uiState = stateBuilder.updateCurrencyBalanceStatus(
                    uiState = uiState,
                    fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = dataState.toSwapCurrencyStatus,
                    emptyAmountState = SwapState.EmptyAmountState(
                        zeroAmountEquivalent = stringReference(
                            BigDecimal.ZERO.format {
                                fiat(
                                    fiatCurrencyCode = selectedAppCurrencyFlow.value.code,
                                    fiatCurrencySymbol = selectedAppCurrencyFlow.value.symbol,
                                )
                            },
                        ),
                    ),
                )
                startLoadingQuotesFromLastState(isSilent = true) // here
            }.flowOn(dispatchers.main).launchIn(modelScope)
            .saveIn(if (isFromCurrency) fromTokenBalanceJobHolder else toTokenBalanceJobHolder)
    }

    /**
     * Handles raw input from the amount text field. [value] is expressed in the currently active
     * input currency (crypto or fiat). The crypto equivalent is always derived and used downstream.
     */
    private fun onAmountChanged(value: String) {
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return
        val fiatRate = fromSwapCurrencyStatus.status.value.fiatRate
        val cryptoDecimals = fromSwapCurrencyStatus.currency.decimals
        val cryptoValue = if (isFiatInput.value && fiatRate != null) {
            value.toCryptoFromFiat(fiatRate, cryptoDecimals)
        } else {
            value
        }
        updateAmount(
            cryptoValue = cryptoValue,
            fieldValue = value,
            forceQuotesUpdate = false,
            reduceBalanceBy = BigDecimal.ZERO,
            isPastedAmount = false,
        )
    }

    /**
     * Applies a crypto amount produced programmatically (max / percent / reduce). The visible field
     * value is converted to the active input currency for display, while quotes still use crypto.
     */
    private fun applyCryptoAmount(
        cryptoAmount: SwapAmount,
        forceQuotesUpdate: Boolean = false,
        reduceBalanceBy: BigDecimal = BigDecimal.ZERO,
    ) {
        val cryptoValue = cryptoAmount.value.parseBigDecimal(cryptoAmount.decimals)
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
        val fiatRate = fromSwapCurrencyStatus?.status?.value?.fiatRate
        val fieldValue = if (fromSwapCurrencyStatus != null && isFiatInput.value && fiatRate != null) {
            cryptoAmount.value.toFiatFromCrypto(fiatRate)
        } else {
            cryptoValue
        }

        updateAmount(
            cryptoValue = cryptoValue,
            fieldValue = fieldValue,
            forceQuotesUpdate = forceQuotesUpdate,
            reduceBalanceBy = reduceBalanceBy,
            isPastedAmount = true,
        )
    }

    private fun updateAmount(
        cryptoValue: String,
        fieldValue: String,
        forceQuotesUpdate: Boolean,
        reduceBalanceBy: BigDecimal,
        isPastedAmount: Boolean,
    ) {
        val from = dataState.fromSwapCurrencyStatus ?: return
        val to = dataState.toSwapCurrencyStatus
        lastAmount.value = cryptoValue
        lastReducedBalanceBy.value = reduceBalanceBy
        updateSourceAmountField(
            from = from,
            cryptoValue = cryptoValue,
            fieldValue = fieldValue,
            isPastedAmount = isPastedAmount,
        )
        if (to != null) quoteEditedAmount(from, to, forceQuotesUpdate)
    }

    private fun updateSourceAmountField(
        from: SwapCurrencyStatus,
        cryptoValue: String,
        fieldValue: String,
        isPastedAmount: Boolean,
    ) {
        val isFiat = isFiatInput.value

        fun renderAmount(source: SwapCurrencyStatus, minimum: BigDecimal?) {
            uiState = stateBuilder.updateSwapAmount(
                uiState = uiState,
                amountRaw = cryptoValue,
                fieldValue = fieldValue,
                isFiatValue = isFiat,
                fromSwapCurrencyStatus = source,
                minTxAmount = minimum,
                isPastedAmount = isPastedAmount,
            )
        }

        if (!isSourceAmountBeforeReceiveTokenEnabled) {
            modelScope.launch {
                val minimum = getMinimumTransactionAmountSyncUseCase(from.userWalletId, from.status).getOrNull()
                renderAmount(from, minimum)
            }
            return
        }

        amountValidationJob.cancel()
        renderAmount(from, null)
        modelScope.launch {
            val minimum = getMinimumTransactionAmountSyncUseCase(from.userWalletId, from.status).getOrNull()
            ensureActive()
            if (minimum != null && cryptoValue.parseBigDecimalOrNull()?.let { it < minimum } == true) {
                val source = dataState.fromSwapCurrencyStatus ?: return@launch
                renderAmount(source, minimum)
            }
        }.saveIn(amountValidationJob)
    }

    private fun revalidateRetainedAmountIfNeeded() {
        if (!isSourceAmountBeforeReceiveTokenEnabled) return
        val from = dataState.fromSwapCurrencyStatus ?: return
        if (lastAmount.value == INITIAL_AMOUNT) return
        val fieldValue = (uiState.sendCardData as? SwapCardState.SwapCardData)?.amountField?.value ?: return
        updateSourceAmountField(
            from = from,
            cryptoValue = lastAmount.value,
            fieldValue = fieldValue,
            isPastedAmount = false,
        )
    }

    private fun discardQuoteForEditedAmount(showLoading: Boolean = true) {
        feeSelectorGeneration++
        quoteResultJob.cancel()
        feeQuoteUpdateJob.cancel()
        singleTaskScheduler.destroyTask()
        dataState = dataState.copy(amount = null, lastLoadedSwapStates = emptyMap())
        uiState = uiState.copy(
            swapButton = uiState.swapButton.copy(isEnabled = false),
            providerState = if (showLoading) ProviderState.Loading() else uiState.providerState,
            notifications = persistentListOf(),
            permissionUM = SwapPermissionUM.Empty,
        )
    }

    private fun quoteEditedAmount(from: SwapCurrencyStatus, to: SwapCurrencyStatus, forceUpdate: Boolean) {
        val isTransfer = isUpdatedToTransferMode(
            fromSwapCurrencyStatus = from,
            toSwapCurrencyStatus = to,
            fromTokenAmount = lastAmount.value,
            forceUpdate = forceUpdate,
        )
        if (isTransfer) return
        if (to.status.value.amount != null) isAmountChangedByUser = true
        if (isSourceAmountBeforeReceiveTokenEnabled) {
            val hasProviders = dataState.selectedPairProviders.isNotEmpty()
            discardQuoteForEditedAmount(showLoading = hasProviders)
            if (!hasProviders) return
        }

        amountDebouncer.debounce(modelScope, DEBOUNCE_AMOUNT_DELAY, forceUpdate = forceUpdate) {
            startLoadingQuotes(
                fromSwapCurrencyStatus = from,
                toSwapCurrencyStatus = to,
                amount = lastAmount.value,
                reduceBalanceBy = lastReducedBalanceBy.value,
                toProvidersList = dataState.selectedPairProviders,
            )
        }
    }

    /**
     * Switches the "from" amount field between crypto and fiat entry. The stored crypto amount stays
     * authoritative; only the displayed value and equivalent are recomputed (no quote reload).
     */
    private fun onCurrencyChange(isFiat: Boolean) {
        if (isPredictionWithdrawFlow) return
        if (isFiat == isFiatInput.value) return
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return
        val fiatRate = fromSwapCurrencyStatus.status.value.fiatRate
        if (isFiat && fiatRate == null) return
        isFiatInput.value = isFiat
        val cryptoValue = lastAmount.value
        val fieldValue = when {
            cryptoValue.isEmpty() -> ""
            isFiat && fiatRate != null -> cryptoValue.toFiatFromCrypto(fiatRate)
            else -> cryptoValue
        }
        updateSourceAmountField(
            from = fromSwapCurrencyStatus,
            cryptoValue = cryptoValue,
            fieldValue = fieldValue,
            isPastedAmount = true,
        )
    }

    private fun onMaxAmountClicked() {
        dataState.fromSwapCurrencyStatus?.let { fromCurrency ->
            val balance = swapInteractor.getTokenBalance(fromCurrency.status)
            applyCryptoAmount(balance)
        }
    }

    private fun onPredefinedPercentSelected(percent: PredefinedPercentAmount) {
        analyticsEventHandler.send(SwapEvents.FastAmountInput(percent))
        if (percent == PredefinedPercentAmount.MAX) {
            onMaxAmountClicked()
            return
        }
        val fromCurrency = dataState.fromSwapCurrencyStatus ?: return
        val newValue = calculateAmountUseCase(
            balance = fromCurrency.status.value.amount ?: BigDecimal.ZERO,
            decimals = fromCurrency.status.currency.decimals,
            percent = percent,
        )

        applyCryptoAmount(SwapAmount(newValue, fromCurrency.status.currency.decimals))
    }

    private fun onReduceAmountClicked(newAmount: SwapAmount, reduceBalanceBy: BigDecimal = BigDecimal.ZERO) {
        applyCryptoAmount(
            cryptoAmount = newAmount,
            forceQuotesUpdate = true,
            reduceBalanceBy = reduceBalanceBy,
        )
    }

    private fun enteredSwapAmount(): SwapAmount? {
        val decimals = dataState.fromSwapCurrencyStatus?.currency?.decimals ?: return null
        val amount = dataState.amount?.parseBigDecimalOrNull() ?: return null
        return SwapAmount(value = amount, decimals = decimals)
    }

    /**
     * A provider, approve type or fee the user picked re-quotes from the entered amount: a cut sized by the previous
     * fee would otherwise stick, since a quoted amount that still fits is kept.
     */
    private fun resetFeeAdjustedRequestIfAny(): Boolean {
        if (!swapFeatureToggles.isMaxFeeCoverageEnabled || dataState.feeAdjustedRequest == null) return false
        dataState = dataState.copy(feeAdjustedRequest = null)
        restartQuotesKeepingFeeSelector()
        return true
    }

    /**
     * Re-quotes without resetting the fee selector to Loading: Loading carries no fee token, so a gasless token the
     * user picked would be dropped and the fee quoted in the coin again. Only the swap is blocked until the new quote.
     */
    private fun restartQuotesKeepingFeeSelector(
        isSelectedProviderFirst: Boolean = false,
        updateFeeBlock: Boolean = true,
    ) {
        uiState = uiState.copy(swapButton = uiState.swapButton.copy(isEnabled = false))
        startLoadingQuotesFromLastState(
            isSilent = true,
            updateFeeBlock = updateFeeBlock,
            firstTickProviders = dataState.selectedProvider?.takeIf { isSelectedProviderFirst }?.let(::listOf),
        )
    }

    /**
     * Quotes the amount [state] asks for once the fee cut it, or once it fits whole again; the field keeps the entered
     * amount. While the fee sheet is open quotes are paused, and the next quote after it closes asks again.
     */
    private fun requoteIfFeeAdjustedAmountChanged(state: SwapState.QuotesLoadedState): Boolean {
        // The fee in an open sheet isn't final yet, so neither the cut amount nor Amount Ready is decided
        if (isFeeChoosingInProgress) return false
        val nextState = dataState.withFeeAdjustedRequestFor(state)
            ?.takeIf { swapFeatureToggles.isMaxFeeCoverageEnabled }
        if (nextState == null) {
            // A fee can still land on the previous amount's quote
            if (dataState.isSelectedQuoteForRequest(state)) {
                flowAnalyticsTracker.onAmountReady(
                    providerType = state.swapProvider.type.name,
                    isTokenFee = getSelectedSwapFee()?.selectedFeeToken?.currency is CryptoCurrency.Token,
                    isReduced = dataState.isRequestFeeAdjusted,
                )
            }
            return false
        }
        flowAnalyticsTracker.onRequote()
        dataState = nextState
        // Only the chosen provider's quote decides whether the cut amount fits; the rest catch up on the next tick.
        // A CEX-like fee doesn't depend on the quote, so it isn't reloaded.
        restartQuotesKeepingFeeSelector(
            isSelectedProviderFirst = true,
            updateFeeBlock = state.quoteFlow == ResolvedFlow.DexLike,
        )
        return true
    }

    @VisibleForTesting
    internal fun onTronReapproveClick(spenderAddress: String, amount: BigDecimal) {
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return
        swapInteractor.requireTronReapproval(
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            spenderAddress = spenderAddress,
            maxAllowance = amount,
        )
        onReduceAmountClicked(SwapAmount(amount, fromSwapCurrencyStatus.currency.decimals))
    }

    private fun onAmountSelected(selected: Boolean) {
        if (selected) {
            analyticsEventHandler.send(SwapEvents.SendTokenBalanceClicked())
        }
    }

    private fun String.toCryptoFromFiat(fiatRate: BigDecimal, cryptoDecimals: Int): String {
        return parseToBigDecimal(cryptoDecimals)
            .divide(fiatRate, cryptoDecimals, RoundingMode.DOWN)
            .parseBigDecimal(cryptoDecimals)
    }

    private fun BigDecimal.toFiatFromCrypto(fiatRate: BigDecimal): String {
        return multiply(fiatRate)
            .parseBigDecimal(FIAT_DECIMALS)
    }

    private fun String.toFiatFromCrypto(fiatRate: BigDecimal): String {
        return (parseBigDecimalOrNull() ?: BigDecimal.ZERO)
            .multiply(fiatRate)
            .parseBigDecimal(FIAT_DECIMALS)
    }

    private fun showAlert(message: TextReference = resourceReference(R.string.common_unknown_error)) {
        messageSender.send(SwapAlertUM.genericError(onConfirmClick = { }, message = message))
    }

    private fun showDemoModeAlert() {
        messageSender.send(
            DialogMessage(
                title = resourceReference(id = R.string.warning_demo_mode_title),
                message = resourceReference(id = R.string.warning_demo_mode_message),
                firstAction = EventMessageAction(
                    title = resourceReference(id = R.string.common_ok),
                    onClick = {},
                ),
            ),
        )
    }

    private fun showJointAccountSwapSourceUnavailableAlert(currency: CryptoCurrency) {
        analyticsEventHandler.send(
            JointAccountFakedoorAnalyticsEvent(
                source = JointAccountFakedoorAnalyticsEvent.Source.MainScreenSwap,
                action = JointAccountFakedoorAnalyticsEvent.Action.Swap,
                blockchain = currency.network.name,
                token = currency.symbol,
            ),
        )
        messageSender.send(
            DialogMessage(
                title = ScenarioUnavailabilityReason.JointAccount.getUnavailabilityReasonTitle(),
                message = ScenarioUnavailabilityReason.JointAccount.getUnavailabilityReasonText(),
                firstAction = EventMessageAction(
                    title = resourceReference(id = R.string.common_ok),
                    onClick = {},
                ),
            ),
        )
    }

    private fun showTransactionErrorAlert(
        error: SwapTransactionState.Error,
        isSwapAttemptAlert: Boolean = false,
        providerName: String? = null,
        amountCurrency: CryptoCurrency? = null,
        onSupportClick: (String) -> Unit = ::onFailedTxEmailClick,
        onDismiss: () -> Unit = {},
    ) {
        val errorAlert = SwapTransactionErrorStateConverter(
            isSwapAttemptAlert = isSwapAttemptAlert,
            providerName = providerName,
            amountCurrency = amountCurrency,
            onDismiss = onDismiss,
            onSupportClick = onSupportClick,
        ).convert(error)
        errorAlert?.let { messageSender.send(it) }
    }

    /** The provider stays hidden until [SwapProcessDataState.selectedPairProviders] is rebuilt for another pair */
    private fun hideProviderIfRejected(provider: SwapProvider, error: SwapTransactionState.Error) {
        val expressError = (error as? SwapTransactionState.Error.ExpressError)?.error?.toExpressError() ?: return
        if (!SwapProviderHidingPolicy.shouldHide(providerId = provider.providerId, error = expressError)) return

        TangemLogger.i("Provider ${provider.providerId} is hidden after swap error ${expressError.code}")
        analyticsEventHandler.send(SwapEvents.ProviderHidden(provider = provider, errorCode = expressError.code))
        dataState = dataState.copy(
            selectedPairProviders = dataState.selectedPairProviders.filterNot { it.providerId == provider.providerId },
        )
    }

    private fun onTangemPaySupportClick(txId: String) {
        val fromUserWalletId = dataState.fromSwapCurrencyStatus?.userWalletId ?: return

        modelScope.launch {
            val metaInfo = getWalletMetaInfoUseCase(fromUserWalletId).getOrNull() ?: return@launch
            val customerId = getTangemPayCustomerIdUseCase(fromUserWalletId).getOrNull()
            val email = FeedbackEmailType.TangemPay.Withdrawal(
                walletMetaInfo = metaInfo,
                customerId = customerId.orEmpty(),
                providerName = dataState.selectedProvider?.name.orEmpty(),
                txId = txId,
            )
            val context = paySupportRouting.context(
                source = PaySupportSource.WITHDRAWAL_ERROR,
                customerId = customerId,
            )
            val event = context?.toRequestSupportEvent() ?: Basic.ButtonSupport(source = ScreensSources.Swap)
            analyticsEventHandler.send(event)
            sendFeedbackEmailUseCase(
                type = email,
                paySupportContext = context,
            ).onLeft { error -> context?.let { openPaySupportAddress(error = error, sourceId = it.source.id) } }
        }
    }

    private fun openPaySupportAddress(error: NoMailAppError, sourceId: String) {
        paySupportSlotNavigation.activate(
            PaySupportAddressComponent.Params(
                address = error.address,
                sourceId = sourceId,
                logsPath = error.attachment?.path,
            ),
        )
    }

    /**
     * Opens [route] in the slot of its card material. Ignored while that slot already shows a sheet, so queued
     * taps never replace an open sheet; [onOpened] runs only when this call actually opened it.
     */
    @VisibleForTesting
    internal fun openBottomSheet(route: SwapBottomSheetRoute, onOpened: () -> Unit = {}) {
        slotFor(route).activate(route) { onOpened() }
    }

    private fun slotFor(route: SwapBottomSheetRoute): SlotNavigation<SwapBottomSheetRoute> =
        if (route.isMaterial) glassSheetSlotNavigation else flatSheetSlotNavigation

    /** Closes the glass (approval) sheet; a provider sheet underneath stays open. */
    private fun closeGlassSheet() {
        glassSheetSlotNavigation.dismiss()
    }

    internal fun dismissFlatSheet() {
        flatSheetSlotNavigation.navigate(
            transformer = { null },
            onComplete = { _, old ->
                if (old is SwapBottomSheetRoute.ChooseProvider) singleTaskScheduler.resumeLastTask(modelScope)
            },
        )
    }

    internal fun dismissGlassSheet() {
        glassSheetSlotNavigation.navigate(
            transformer = { null },
            onComplete = { _, old ->
                when (old) {
                    is SwapBottomSheetRoute.GiveApproval -> startLoadingQuotesFromLastState(isSilent = true)
                    is SwapBottomSheetRoute.Slippage -> singleTaskScheduler.resumeLastTask(modelScope)
                    else -> Unit
                }
            },
        )
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun createUiActions(): UiActions {
        return UiActions(
            onAmountChanged = { onAmountChanged(it) },
            onCurrencyChange = { onCurrencyChange(it) },
            onSwapClick = {
                onSwapClick()
                val fromCurrency = dataState.fromSwapCurrencyStatus?.currency
                val toCurrency = dataState.toSwapCurrencyStatus?.currency
                if (fromCurrency != null && toCurrency != null) {
                    analyticsEventHandler.send(
                        SwapEvents.ButtonSwapClicked(
                            fromCurrency = fromCurrency,
                            toCurrency = toCurrency,
                            swapUIMode = uiState.swapUIMode,
                            slippage = appliedSlippagePercent(),
                        ),
                    )
                }
            },
            onTransferClick = {
                onTransferClick()
            },
            onChangeCardsClicked = {
                onChangeCardsClicked()
                analyticsEventHandler.send(SwapEvents.ButtonSwipeClicked())
            },
            onBackClicked = { router.pop() },
            onMaxAmountSelected = ::onMaxAmountClicked,
            onPredefinedPercentSelected = ::onPredefinedPercentSelected,
            onReduceToAmount = ::onReduceAmountClicked,
            onReduceByAmount = ::onReduceAmountClicked,
            onApproveClick = {
                val approval = getApprovalParams()
                if (approval != null) {
                    openBottomSheet(SwapBottomSheetRoute.GiveApproval(approval)) {
                        singleTaskScheduler.cancelTask()
                        sendGivePermissionClickedEvent()
                    }
                }
            },
            onTronReapproveClick = ::onTronReapproveClick,
            onApproveTypeSelect = { provider ->
                val approval = getSelectApprovalTypeParams(provider)
                if (approval != null) {
                    openBottomSheet(SwapBottomSheetRoute.SelectApprovalType(approval))
                }
            },
            onAmountSelected = { onAmountSelected(it) },
            onProviderClick = { providerId ->
                openBottomSheet(SwapBottomSheetRoute.ChooseProvider) {
                    singleTaskScheduler.cancelTask()
                    analyticsEventHandler.send(SwapEvents.ProviderClicked())
                    val states = dataState.getLastLoadedSuccessStates()
                    providersSheetSource.value = stateBuilder.buildProvidersSheetSource(
                        selectedProviderId = providerId,
                        pricesLowerBest = getPricesLowerBest(providerId, states),
                        providersStates = dataState.lastLoadedSwapStates,
                        needApplyFCARestrictions = userCountry.needApplyFCARestrictions(),
                    )
                }
            },
            onProviderSelect = { providerId ->
                val provider = findAndSelectProvider(providerId)
                val swapState = dataState.lastLoadedSwapStates[provider]
                val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
                val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus
                val isNotNullCurrency = fromSwapCurrencyStatus != null && toSwapCurrencyStatus != null
                if (provider != null && swapState != null && isNotNullCurrency) {
                    val isRequoting = resetFeeAdjustedRequestIfAny()
                    // Set before the selected state renders below: the previous provider's fee would enable the swap
                    feeSelectorRepository.state.value = FeeSelectorUM.Loading
                    modelScope.launch(dispatchers.default) {
                        updateFeePaidCryptoCurrencyFor(fromSwapCurrencyStatus)
                        if (!isRequoting) {
                            feeSelectorReloadTrigger.triggerUpdate()
                        }
                    }
                    analyticsEventHandler.send(SwapEvents.ProviderChosen(provider))
                    dismissFlatSheet()
                    modelScope.launch {
                        setupLoadedState(
                            provider = provider,
                            state = swapState,
                            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                            toSwapCurrencyStatus = toSwapCurrencyStatus,
                        )
                    }
                }
            },
            openTokenDetailsScreen = { cryptoCurrency ->
                val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return@UiActions
                val route = TokenDetailsFeatureEntry(
                    userWalletId = fromSwapCurrencyStatus.userWalletId,
                    currency = cryptoCurrency,
                )

                router.push(route)
            },
            onRetryClick = {
                startLoadingQuotesFromLastState()
            },
            onLinkClick = urlOpener::openUrl,
            onSelectTokenClick = { direction ->
                if (uiState.swapButton.isInProgress) return@UiActions
                singleTaskScheduler.cancelTask() // Need to stop auto quotes fetching
                router.push(
                    SwapRoute.SelectToken(isFromDirection = direction == TokenSelectionDirection.FROM),
                )
            },
            onSuccess = {
                router.replaceAll(SwapRoute.Success)
            },
            onSwapUIModeChange = ::onSwapUIModeChange,
            onSwapTypeMenuOpened = ::onSwapTypeMenuOpened,
            onTronBannerShown = ::incrementTronTokenFeeShowCount,
            onSlippageClick = ::onSlippageClick,
        )
    }

    @VisibleForTesting
    internal fun onSlippageClick() {
        val provider = dataState.selectedProvider ?: return
        val defaultPercent = dataState.defaultSlippage(provider) ?: return
        val params = SwapSlippageComponent.Params(
            provider = provider,
            defaultPercent = defaultPercent,
            customSlippage = dataState.slippage.customOrNull,
            onConfirm = ::onSlippageConfirm,
            onCloseClick = ::dismissGlassSheet,
        )
        openBottomSheet(SwapBottomSheetRoute.Slippage(params)) {
            singleTaskScheduler.cancelTask()
            sendSlippageEvent(SwapEvents::ButtonSlippage)
            if (dataState.slippage.isResetHighlighted) {
                dataState = dataState.copy(slippage = SwapSlippageState.Default())
            }
            refreshSlippageUM()
        }
    }

    @VisibleForTesting
    internal fun onSlippageConfirm(customSlippage: BigDecimal?) {
        (customSlippage ?: dataState.selectedProvider?.let(dataState::defaultSlippage))?.let { confirmedSlippage ->
            sendSlippageEvent { from, to -> SwapEvents.ButtonSlippageConfirm(from, to, confirmedSlippage) }
        }
        val isChanged = customSlippage != dataState.slippage.customOrNull
        dataState = dataState.copy(
            slippage = customSlippage
                ?.let { SwapSlippageState.Custom(value = it, quoteKey = currentSlippageQuoteKey()) }
                ?: SwapSlippageState.Default(),
        )
        refreshSlippageUM()
        if (isChanged) startLoadingQuotesFromLastState(isSilent = true)
        dismissGlassSheet()
    }

    private fun sendSlippageEvent(createEvent: (from: CryptoCurrency, to: CryptoCurrency) -> SwapEvents) {
        val fromCurrency = dataState.fromSwapCurrencyStatus?.currency ?: return
        val toCurrency = dataState.toSwapCurrencyStatus?.currency ?: return
        analyticsEventHandler.send(createEvent(fromCurrency, toCurrency))
    }

    /** The provider's quote carries the slippage it actually applied, which may differ from the one requested. */
    private fun appliedSlippagePercent(): BigDecimal? {
        val provider = dataState.selectedProvider ?: return null
        val defaultPercent = dataState.defaultSlippage(provider)
        return dataState.getCurrentLoadedSwapState()?.slippage
            ?: provider.acceptedSlippageOrNull(dataState.slippage.customOrNull, defaultPercent)
            ?: defaultPercent
    }

    private fun currentSlippageQuoteKey(): SlippageQuoteKey? {
        val from = dataState.fromSwapCurrencyStatus ?: return null
        val to = dataState.toSwapCurrencyStatus ?: return null
        val amount = dataState.amount ?: return null
        return SlippageQuoteKey(from, to, amount)
    }

    /**
     * Only quotes requested without a custom slippage carry the pair default: a custom one is echoed back. A custom
     * slippage goes only to providers that accept it, so this is decided per quote. Merged per provider, so a provider
     * missing from this response keeps the default it had for the same pair and amount.
     */
    @VisibleForTesting
    internal fun rememberQuoteDefaultSlippages(quoteKey: SlippageQuoteKey, states: Map<SwapProvider, SwapState>) {
        val loaded = states.getLastLoadedSuccessStates().entries
            .filter { (_, state) -> state.requestedCustomSlippage == null }
            .mapNotNull { (provider, state) -> state.slippage?.let { provider.providerId to it } }
            .toMap()
        if (loaded.isEmpty()) return
        val previous = dataState.quoteDefaultSlippages?.takeIf { it.quoteKey == quoteKey }?.byProviderId.orEmpty()
        dataState = dataState.copy(
            quoteDefaultSlippages = QuoteDefaultSlippages(quoteKey = quoteKey, byProviderId = previous + loaded),
        )
    }

    @VisibleForTesting
    internal fun resetCustomSlippageIfQuoteChanged(quoteKey: SlippageQuoteKey) {
        val slippage = dataState.slippage as? SwapSlippageState.Custom ?: return
        if (slippage.quoteKey != quoteKey) resetCustomSlippage()
    }

    /**
     * The provider applies a custom slippage only if it supports it and the value is in its range, otherwise it
     * falls back to its default for the pair and amount. Null comes from responses without slippage.
     */
    @VisibleForTesting
    internal fun resetCustomSlippageIfNotApplied(appliedSlippage: BigDecimal?) {
        val customSlippage = dataState.slippage.customOrNull ?: return
        if (appliedSlippage != null && appliedSlippage.compareTo(customSlippage) != 0) resetCustomSlippage()
    }

    private fun resetCustomSlippage() {
        dataState = dataState.copy(slippage = SwapSlippageState.Default(isResetHighlighted = true))
        refreshSlippageUM()
    }

    private fun refreshSlippageUM() {
        val provider = dataState.selectedProvider ?: return
        val toAccount = dataState.toSwapCurrencyStatus?.account ?: return
        uiState = stateBuilder.updateSlippage(
            uiState = uiState,
            swapProvider = provider,
            slippage = dataState.slippage,
            defaultSlippage = dataState.defaultSlippage(provider),
            toAccount = toAccount,
        )
    }

    private fun onSwapUIModeChange(mode: SwapUIMode) {
        val currentMode = uiState.swapUIMode
        if (currentMode == mode) return
        analyticsEventHandler.send(
            SwapEvents.SwapTypeReSelection(typeFrom = currentMode, typeTo = mode),
        )
        uiState = uiState.copy(swapUIMode = mode)
        modelScope.launch { setSwapUiModeUseCase(mode) }
    }

    private fun onSwapTypeMenuOpened() {
        val fromCurrency = dataState.fromSwapCurrencyStatus?.currency
        val toCurrency = dataState.toSwapCurrencyStatus?.currency
        analyticsEventHandler.send(
            SwapEvents.SwapTypeSelect(
                provider = dataState.selectedProvider,
                sendToken = fromCurrency?.symbol.orEmpty(),
                sendBlockchain = fromCurrency?.network?.name.orEmpty(),
                receiveToken = toCurrency?.symbol,
                receiveBlockchain = toCurrency?.network?.name,
            ),
        )
    }

    private fun incrementTronTokenFeeShowCount() {
        // Fired once per banner appearance from the UI (tied to the banner's composition lifecycle),
        // so the show-count advances per appearance rather than on every transfer-state rebuild.
        modelScope.launch {
            swapTransferInteractor.incrementTronTokenFeeShowCount(
                cryptoCurrencyStatus = dataState.fromSwapCurrencyStatus?.status,
            )
        }
    }

    private fun selectWalletInSelector(
        fromSwapCurrencyStatus: SwapCurrencyStatus?,
        toSwapCurrencyStatus: SwapCurrencyStatus?,
    ) {
        if (fromSwapCurrencyStatus != null && toSwapCurrencyStatus == null) {
            chooseFromTokenBridge.selectWalletTab(fromSwapCurrencyStatus.userWalletId)
            chooseToTokenBridge.selectWalletTab(fromSwapCurrencyStatus.userWalletId)
        } else if (fromSwapCurrencyStatus == null && toSwapCurrencyStatus != null) {
            chooseFromTokenBridge.selectWalletTab(toSwapCurrencyStatus.userWalletId)
            chooseToTokenBridge.selectWalletTab(toSwapCurrencyStatus.userWalletId)
        } else if (fromSwapCurrencyStatus != null && toSwapCurrencyStatus != null) {
            chooseFromTokenBridge.selectWalletTab(fromSwapCurrencyStatus.userWalletId)
            chooseToTokenBridge.selectWalletTab(toSwapCurrencyStatus.userWalletId)
        }
    }

    private fun filterTokensFromSelector() {
        val baseFilter = { accountStatus: AccountStatus, currencyStatus: CryptoCurrencyStatus ->
            if (currencyStatus.currency.isCustom) {
                false
            } else {
                val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
                val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus

                (fromSwapCurrencyStatus?.account?.accountId != accountStatus.accountId ||
                    fromSwapCurrencyStatus.currency.id != currencyStatus.currency.id) &&
                    (toSwapCurrencyStatus?.account?.accountId != accountStatus.accountId ||
                        toSwapCurrencyStatus.currency.id != currencyStatus.currency.id)
            }
        }

        val fromFilter = if (isTangemPayWithdrawFlow) {
            // Restrict the selector to the account's own tokens, including the currently-selected FROM: unlike
            // the regular baseFilter (which excludes the already-picked FROM/TO so the user can't pick the same
            // token twice), once initTokens() resolves FROM to an account token, applying that exclusion here
            // would filter it out and leave the selector empty. The TO exclusion is moot: TO is always a
            // different currency.
            { accountStatus: AccountStatus, _: CryptoCurrencyStatus -> accountStatus is AccountStatus.Payment }
        } else {
            baseFilter
        }

        chooseFromTokenBridge.tokenFilter.value = fromFilter

        if (!isPredictionWithdrawFlow) {
            chooseToTokenBridge.tokenFilter.value = baseFilter
        }
    }

    private fun CryptoCurrency.Token.toPredefinedToken(): PredefinedTokenToAdd? {
        val rawId = id.rawCurrencyId ?: return null
        return PredefinedTokenToAdd(
            token = RawMarketToken(id = rawId, name = name, symbol = symbol),
            network = TokenMarketInfo.Network(
                networkId = network.rawId,
                isExchangeable = false,
                contractAddress = contractAddress,
                decimalCount = decimals,
            ),
            iconUrl = iconUrl,
        )
    }

    private fun observePredictionWithdrawDestinations() {
        if (!isPredictionWithdrawFlow) return
        multiAccountStatusListSupplier()
            .map { statusLists -> statusLists.portfolioCurrencies() }
            .distinctUntilChanged()
            .onEach { portfolio -> loadPredictionWithdrawDestinations(portfolio).onLeft { showAlert() } }
            .launchIn(modelScope)
    }

    private suspend fun loadPredictionWithdrawDestinations(
        portfolio: List<CryptoCurrency>,
    ): Either<PolymarketBridgeError, Map<CryptoCurrency.ID, PredictionWithdrawDestination>> =
        getPredictionWithdrawDestinationsUseCase(portfolio)
            .onLeft { error -> TangemLogger.e("Unable to load the prediction withdraw destinations: $error") }
            .onRight { destinations -> predictionWithdrawDestinations = destinations }

    private suspend fun predictionWithdrawDestination(currencyId: CryptoCurrency.ID): PredictionWithdrawDestination? {
        val destinations = predictionWithdrawDestinations
            ?: loadPredictionWithdrawDestinations(multiAccountStatusListSupplier().first().portfolioCurrencies())
                .getOrNull()
        return destinations?.get(currencyId)
    }

    private fun List<AccountStatusList>.portfolioCurrencies(): List<CryptoCurrency> = flatMap { statusList ->
        statusList.accountStatuses
            .filterIsInstance<AccountStatus.CryptoPortfolio>()
            .flatMap { it.flattenCurrencies() }
            .map { it.currency }
    }

    private fun sendTransactionSentEvent(
        fromToken: CryptoCurrency,
        feeType: AnalyticsParam.FeeType,
        feeCryptoCurrency: CryptoCurrencyStatus?,
        isTransfer: Boolean,
        isFeeSponsored: Boolean = false,
    ) {
        val feeAssetType = when {
            isFeeSponsored -> AnalyticsParam.FeeAssetType.Sponsored
            feeCryptoCurrency?.currency is CryptoCurrency.Coin -> AnalyticsParam.FeeAssetType.Coin
            else -> AnalyticsParam.FeeAssetType.Token
        }
        val blockchain = fromToken.network.name
        val feeToken = getFeeToken().symbol
        val sentFrom = if (isTransfer) {
            AnalyticsParam.TxSentFrom.Transfer(
                blockchain = blockchain,
                token = fromToken.symbol,
                feeType = feeType,
                feeToken = feeToken,
                feeAssetType = feeAssetType,
            )
        } else {
            AnalyticsParam.TxSentFrom.Swap(
                blockchain = blockchain,
                token = fromToken.symbol,
                feeType = feeType,
                feeToken = feeToken,
                feeAssetType = feeAssetType,
            )
        }
        analyticsEventHandler.send(
            Basic.TransactionSent(
                sentFrom = sentFrom,
                memoType = Basic.TransactionSent.MemoType.Null,
                isCustomToken = fromToken.isCustom,
                isCustomFeeToken = getFeeToken().isCustom,
            ),
        )
    }

    private fun getFeeToken(): CryptoCurrency {
        val fromToken = requireNotNull(dataState.fromSwapCurrencyStatus) {
            "fromCryptoCurrency should not be null"
        }
        return getSelectedSwapFee()?.selectedFeeToken?.currency ?: fromToken.currency
    }

    private fun findAndSelectProvider(providerId: String): SwapProvider? {
        val selectedProvider = dataState.lastLoadedSwapStates.keys.firstOrNull { it.providerId == providerId }
        if (selectedProvider != null) {
            dataState = dataState.copy(
                selectedProvider = selectedProvider,
            )
        }
        return selectedProvider
    }

    private fun getPricesLowerBest(selectedProviderId: String, state: SuccessLoadedSwapData): Map<String, Float> {
        val selectedProviderEntry =
            state.filter { entry -> entry.key.providerId == selectedProviderId }.entries.firstOrNull()
                ?: return emptyMap()
        val selectedProviderRate = selectedProviderEntry.value.toTokenInfo.tokenAmount.value
        val hundredPercent = BigDecimal("100")
        return state.entries.mapNotNull { entry ->
            val amount = entry.value.toTokenInfo.tokenAmount.value
            if (entry.key != selectedProviderEntry.key && amount.signum() != 0) {
                val percentDiff = BigDecimal.ONE.minus(
                    selectedProviderRate.divide(amount, RoundingMode.HALF_UP),
                ).multiply(hundredPercent)
                entry.key.providerId to percentDiff.setScale(2, RoundingMode.HALF_UP).toFloat()
            } else {
                null
            }
        }.toMap()
    }

    private fun createSelectedAppCurrencyFlow(): StateFlow<AppCurrency> {
        return getSelectedAppCurrencyUseCase().map { maybeAppCurrency ->
            maybeAppCurrency.getOrElse { AppCurrency.Default }
        }.stateIn(
            scope = modelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppCurrency.Default,
        )
    }

    private suspend fun handlePairUnavailable(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ) {
        val toRequirement = swapInteractor.getUnfulfilledReceiveRequirement(toSwapCurrencyStatus)
        if (toRequirement != null) {
            handleDestinationRequirementBlocked(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
                requirement = toRequirement,
            )
        } else {
            handleSwapNotSupported(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
            )
        }
    }

    private fun resetBlockedPairAmountIfNeeded() {
        if (!isSourceAmountBeforeReceiveTokenEnabled) {
            amountValidationJob.cancel()
            lastReducedBalanceBy.value = BigDecimal.ZERO
            lastAmount.value = INITIAL_AMOUNT
            isFiatInput.value = false
        }
    }

    private fun handleDestinationRequirementBlocked(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
        requirement: AssetRequirementsCondition,
    ) {
        singleTaskScheduler.cancelTask()
        resetBlockedPairAmountIfNeeded()
        uiState = stateBuilder.createDestinationRequirementBlockedState(
            uiStateHolder = uiState,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
            requirement = requirement,
            onAssociateClick = {
                router.push(
                    TokenDetailsFeatureEntry(
                        userWalletId = toSwapCurrencyStatus.userWalletId,
                        currency = toSwapCurrencyStatus.currency,
                    ),
                )
            },
        )
    }

    private fun handleSwapNotSupported(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ) {
        val fromCurrency = fromSwapCurrencyStatus.currency
        val toCurrency = toSwapCurrencyStatus.currency
        analyticsEventHandler.send(
            SwapEvents.NoticeUnavailableToSwapPair(
                sendToken = fromCurrency.symbol,
                receiveToken = toCurrency.symbol,
                sendBlockchain = fromCurrency.network.name,
                receiveBlockchain = toCurrency.network.name,
            ),
        )
        // Cancel periodic quote task if selected token is not supported
        singleTaskScheduler.cancelTask()

        resetBlockedPairAmountIfNeeded()
        uiState = stateBuilder.createSwapNotSupportedState(
            uiStateHolder = uiState,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
        )
    }

    private suspend fun resolveAccountTopUpDestination(
        from: SwapCurrencyStatus,
        currentTo: SwapCurrencyStatus?,
    ): SwapCurrencyStatus? = when {
        currentTo == null -> null
        isAccountTopUp -> resolvePaymentTopUpDestination(from = from, currentTo = currentTo)
        isPredictionTopUpFlow -> resolvePredictionTopUpDestination(from = from, currentTo = currentTo)
        else -> currentTo
    }

    /**
     * Keeps the anchored TO in step with the source the user picked: an account currency identical to it makes
     * the operation a plain transfer, another account currency on the same network keeps the swap within that
     * network. Falls back to the currently anchored currency (the account's default) for anything else.
     */
    private suspend fun resolvePaymentTopUpDestination(
        from: SwapCurrencyStatus,
        currentTo: SwapCurrencyStatus,
    ): SwapCurrencyStatus {
        val accountCurrencies = accountUnderlyingCurrencies.get(params.userWalletId)
        if (accountCurrencies.size < 2) return currentTo

        val sameCurrency = accountCurrencies.firstOrNull { it.currency.id == from.currency.id }
        val sameNetwork = accountCurrencies.firstOrNull { it.currency.network.id == from.currency.network.id }
        val resolved = sameCurrency ?: sameNetwork ?: return currentTo

        return if (resolved.currency.id == currentTo.currency.id) currentTo else currentTo.copy(status = resolved)
    }

    private suspend fun resolvePredictionTopUpDestination(
        from: SwapCurrencyStatus,
        currentTo: SwapCurrencyStatus,
    ): SwapCurrencyStatus {
        val depositCurrencies = getPredictionDepositCurrencyStatusesUseCase(params.userWalletId)
        val sourceAsset = PolymarketDepositAsset.CATALOG.firstOrNull { it.isAssetOf(from.currency) }
        val sameToken = sourceAsset?.let { asset -> depositCurrencies.firstOrNull { asset.isAssetOf(it.currency) } }
        val sameNetwork = depositCurrencies.firstOrNull { it.currency.network.rawId == from.currency.network.rawId }
        val resolved = sameToken ?: sameNetwork ?: depositCurrencies.firstOrNull() ?: return currentTo

        return if (resolved.currency == currentTo.currency) currentTo else currentTo.copy(status = resolved)
    }

    private suspend fun resolvePredictionTopUpLimits(receiveCurrency: CryptoCurrency?): PredictionTopUpLimits? {
        if (!isPredictionTopUpFlow || receiveCurrency == null) return null

        return predictionTopUpLimitsResolver.resolve(params.userWalletId, receiveCurrency)
    }

    private fun SwapStateHolder.withAccountFlowPresentation(): SwapStateHolder = withAccountFlowPresentation(
        accountFlow = accountFlow,
        isReverseLocked = isReverseLocked,
        accountBalance = if (isPredictionWithdrawFlow || isCollectiblesWithdrawFlow) {
            dataState.fromSwapCurrencyStatus?.status?.value?.amount
        } else {
            dataState.toSwapCurrencyStatus?.status?.value?.amount
        },
    )

    // Mode-based detection (accountFlow is Withdraw) covers the Tangem Pay withdraw-via-swap entry
    // point, but a regular swap entry (accountFlow == null) still lets the user manually pick the
    // Payment account as FROM (Settings.SwapFrom keeps the payment account visible) — preserve the
    // legacy slot-based safety net for that case so it still routes through CEX-only/withdrawal
    // handling instead of being treated as an ordinary swap.
    fun isTangemPayWithdrawal(fromSwapCurrencyStatus: SwapCurrencyStatus? = dataState.fromSwapCurrencyStatus): Boolean {
        return accountFlow is AccountFlow.Withdraw || fromSwapCurrencyStatus?.account is Account.Payment
    }

    private fun List<SwapPairLeast>.filterTangemPayProviders(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ) = map { pair ->
        val pairFromSwapCurrencyStatus = swapInteractor.extractFromSwapCurrencyFromPair(
            pair = pair,
            fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            toSwapCurrencyStatus = toSwapCurrencyStatus,
        )
        val isCexOnly = isTangemPayWithdrawal(pairFromSwapCurrencyStatus) ||
            isMoneyWithdrawFlow ||
            pairFromSwapCurrencyStatus?.account is Account.Money
        pair.copy(
            providers = pair.providers.filterIf(isCexOnly) { provider ->
                provider.type == ExchangeProviderType.CEX
            },
        )
    }

    private fun List<SwapPairLeast>.filterCollectiblesTopUpProviders(): List<SwapPairLeast> {
        if (!isCollectiblesTopUpFlow) return this

        return map { pair ->
            pair.copy(
                providers = pair.providers.filter { provider ->
                    provider.type != ExchangeProviderType.CEX ||
                        SwapProviderCollectiblesPolicy.isTopUpCexAllowed(provider.providerId)
                },
            )
        }
    }

    private fun List<SwapPairLeast>.filterCollectiblesWithdrawalProviders(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        toSwapCurrencyStatus: SwapCurrencyStatus,
    ): List<SwapPairLeast> {
        if (!isCollectiblesWithdrawFlow) return this

        return map { pair ->
            val isWithdrawal = swapInteractor.extractFromSwapCurrencyFromPair(
                pair = pair,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                toSwapCurrencyStatus = toSwapCurrencyStatus,
            )?.account is Account.Collectibles

            pair.copy(
                providers = pair.providers.filterIf(isWithdrawal) { provider ->
                    provider.type == ExchangeProviderType.CEX &&
                        SwapProviderCollectiblesPolicy.isWithdrawalCexAllowed(provider.providerId)
                },
            )
        }
    }

    private fun sendNoticePermissionNeededEvent() {
        val sendTokenSymbol = dataState.fromSwapCurrencyStatus?.currency?.symbol ?: return
        val receiveTokenSymbol = dataState.toSwapCurrencyStatus?.currency?.symbol ?: return
        val provider = dataState.selectedProvider ?: return
        analyticsEventHandler.send(
            SwapEvents.NoticePermissionNeeded(
                sendToken = sendTokenSymbol,
                receiveToken = receiveTokenSymbol,
                provider = provider,
            ),
        )
    }

    private fun sendGivePermissionClickedEvent() {
        val sendTokenSymbol = dataState.toSwapCurrencyStatus?.currency?.symbol ?: return
        val receiveTokenSymbol = dataState.toSwapCurrencyStatus?.currency?.symbol ?: return
        val provider = dataState.selectedProvider ?: return
        analyticsEventHandler.send(
            SwapEvents.ButtonGivePermissionClicked(
                sendToken = sendTokenSymbol,
                receiveToken = receiveTokenSymbol,
                provider = provider,
            ),
        )
    }

    /**
     * The express deal exists on the backend from the moment the swap is sent, so the history sync is asked for
     * it right away instead of waiting for the next screen open — its status is polled from the local rows.
     */
    private fun notifySwapExecuted(userWalletId: UserWalletId, txId: String) {
        appTxHistoryFetcher.invoke(
            TxHistoryFetchTrigger.OnExpressOperationExecute(
                walletId = userWalletId,
                type = TxHistoryFetchTrigger.OnExpressOperationExecute.Swap,
                txId = txId,
            ),
        )
    }

    private fun updateWalletBalance() {
        val toAccount = dataState.toSwapCurrencyStatus?.account
        val fromAccount = dataState.fromSwapCurrencyStatus?.account

        val balanceStatus = if (fromAccount is Account.Collectibles) {
            dataState.toSwapCurrencyStatus
        } else {
            dataState.fromSwapCurrencyStatus
        }

        balanceStatus?.let { status ->
            modelScope.launch {
                withContext(NonCancellable) {
                    updateForBalance(status.userWalletId, status.currency.network)
                }
            }
        }

        when {
            toAccount is Account.Collectibles || fromAccount is Account.Collectibles ->
                refreshAccountWithDelay(accountName = "collectibles vault") {
                    collectiblesAccountStatusFetcher(CollectiblesAccountStatusFetcher.Params(params.userWalletId))
                }
            toAccount is Account.Money || fromAccount is Account.Money ->
                refreshAccountWithDelay(accountName = "money account") {
                    txHistoryContentUpdateEmitter.triggerUpdate()
                    moneyAccountStatusFetcher(MoneyAccountStatusFetcher.Params(params.userWalletId))
                }
        }
    }

    private fun refreshAccountWithDelay(accountName: String, fetch: suspend () -> Either<Throwable, Unit>) {
        modelScope.launch {
            withContext(NonCancellable) {
                delay(UPDATE_BALANCE_DELAY_MILLIS)
                fetch().onLeft { error -> TangemLogger.e("Unable to refresh the $accountName", error) }
            }
        }
    }

    /**
     * A sponsored swap the gasless service may have broadcast is usually reported when the connection drops, so the
     * refresh done at send time fails too. Refreshing once the alert is closed shows the spent balance or the
     * pending transaction, which blocks sending the same swap again.
     */
    private fun refreshBalanceIfMaybeSent(error: SwapTransactionState.Error) {
        val gaslessError = (error as? SwapTransactionState.Error.SolanaGaslessError)?.error
        if (gaslessError !is SolanaGaslessError.MaybeSent) return
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return
        modelScope.launch {
            withContext(NonCancellable) {
                updateForBalance(
                    userWalletId = fromSwapCurrencyStatus.userWalletId,
                    network = fromSwapCurrencyStatus.currency.network,
                    delayMillis = 0L,
                )
            }
        }
    }

    private suspend fun updateForBalance(
        userWalletId: UserWalletId,
        network: Network,
        delayMillis: Long = UPDATE_BALANCE_DELAY_MILLIS,
    ) {
        updateDelayedCurrencyStatusUseCase(
            userWalletId = userWalletId,
            network = network,
            delayMillis = delayMillis,
        )
        balanceContributionsRefresher(userWalletId = userWalletId, network = network)
    }

    private fun triggerPromoProviderEvent(recommendedProvider: SwapProvider?, bestQuotesProvider: SwapProvider?) {
        // for now send event only for changelly
        if (recommendedProvider == null ||
            recommendedProvider.providerId != CHANGELLY_PROVIDER_ID ||
            bestQuotesProvider == null
        ) {
            return
        }
        val event = if (recommendedProvider.providerId == bestQuotesProvider.providerId) {
            SwapEvents.ChangellyActivity(SwapEvents.ChangellyActivity.PromoState.Native)
        } else {
            SwapEvents.ChangellyActivity(SwapEvents.ChangellyActivity.PromoState.Recommended)
        }
        analyticsEventHandler.send(event = event)
    }

    private fun onTangemPayWithdrawalError(txId: String?) {
        showTransactionErrorAlert(
            error = SwapTransactionState.Error.TangemPayWithdrawalError(txId.orEmpty()),
            onSupportClick = ::onTangemPaySupportClick,
        )
    }

    private fun onFailedTxEmailClick(errorMessage: String) {
        modelScope.launch {
            val transaction = dataState.getCurrentLoadedSwapState()?.swapDataModel?.transaction
            val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus
            val fromCurrency = fromSwapCurrencyStatus?.currency ?: params.fromCryptoCurrency
            val fromWalletId = fromSwapCurrencyStatus?.userWalletId ?: params.userWalletId
            val network = fromCurrency?.network
            val fee = getSelectedSwapFee()?.fee

            saveBlockchainErrorUseCase(
                error = BlockchainErrorInfo(
                    errorMessage = errorMessage,
                    networkId = network?.id,
                    destinationAddress = transaction?.txTo.orEmpty(),
                    tokenSymbol = fromCurrency?.symbol.orEmpty(),
                    amount = dataState.amount.orEmpty(),
                    fee = fee?.amount?.value?.toString().orEmpty(),
                ),
            )

            val metaInfo = getWalletMetaInfoUseCase(fromWalletId).getOrElse { error("CardInfo must be not null") }

            val email = FeedbackEmailType.SwapProblem(
                walletMetaInfo = metaInfo,
                providerName = dataState.selectedProvider?.name.orEmpty(),
                txId = transaction?.txId.orEmpty(),
            )

            analyticsEventHandler.send(Basic.ButtonSupport(source = ScreensSources.Swap))
            sendFeedbackEmailUseCase(email)
        }
    }

    /**
     * Builds a [SwapFee] from the current fee selector state. Returns null
     * when the selector isn't in a `Content` state (e.g. still loading, error). Mirrors the
     * mapping rules from the redesign plan:
     *  - `transactionFeeResult` comes from `transactionFeeExtended` (gasless) or `fees` (native).
     *  - `fee` is the user-selected `FeeItem.fee` (authoritative).
     *  - `feeBucket` is mapped from the `FeeItem` variant.
     *  - `selectedFeeToken` is the fee currency from `feeExtraInfo`.
     *  - `otherNativeFee` is sourced from `dataState.swapDataModel.transaction` (DEX bridge only).
     */
    private fun getSelectedSwapFee(): SwapFee? {
        val feeStateUM = feeSelectorRepository.state.value as? FeeSelectorUM.Content
        if (feeStateUM == null) {
            TangemLogger.e(
                messageString = "getSelectedSwapFee: FeeSelectorUM is not Content: $feeStateUM, returning null",
                shouldSanitize = false,
            )
            return null
        }
        val transactionFeeExtended = feeStateUM.feeExtraInfo.transactionFeeExtended
        val transactionFeeResult =
            transactionFeeExtended?.let { TransactionFeeResult.from(it) } ?: TransactionFeeResult.from(feeStateUM.fees)
        return SwapFee(
            fee = feeStateUM.selectedFeeItem.fee,
            transactionFeeResult = transactionFeeResult,
            selectedFeeToken = feeStateUM.feeExtraInfo.feeCryptoCurrencyStatus,
            otherNativeFee = resolveOtherNativeFee(),
            feeBucket = feeStateUM.selectedFeeItem.toFeeBucket(),
            isSponsored = feeStateUM.feeExtraInfo.sponsoredFee.isSelected,
        )
    }

    /**
     * [REDACTED_TASK_KEY] — Phase 4. Extracts the bridge protocol fee from the cached
     * [SwapDataModel.transaction] payload (DEX bridge providers carry `otherNativeFeeWei`).
     *
     * The UI's `FeeSelectorUM` doesn't carry this value, so we read it from the most-recent
     * swap data. Returns [BigDecimal.ZERO] when no swap data is cached, the transaction is not
     * a DEX payload, or `otherNativeFeeWei` is null (non-bridge providers).
     */
    private fun resolveOtherNativeFee(): BigDecimal {
        val transaction =
            dataState.getCurrentLoadedSwapState()?.swapDataModel?.transaction as? ExpressTransactionModel.DEX
                ?: return BigDecimal.ZERO
        val otherNativeFeeWei = transaction.otherNativeFeeWei ?: return BigDecimal.ZERO
        val nativeDecimals = dataState.fromSwapCurrencyStatus?.currency?.network?.let { network ->
            Blockchain.fromNetworkId(network.rawId)?.decimals()
        } ?: return BigDecimal.ZERO
        return otherNativeFeeWei.movePointLeft(nativeDecimals)
    }

    private fun FeeItem.toFeeBucket(): FeeBucket = when (this) {
        is FeeItem.Slow -> FeeBucket.SLOW
        is FeeItem.Market -> FeeBucket.MARKET
        is FeeItem.Fast -> FeeBucket.FAST
        is FeeItem.Suggested -> FeeBucket.SUGGESTED
        is FeeItem.Custom -> FeeBucket.CUSTOM
        is FeeItem.Loading -> FeeBucket.MARKET
    }

    inner class FeeSelectorRepository : SwapFeeSelectorBlockComponent.ModelRepositoryExtended {

        override val state = MutableStateFlow<FeeSelectorUM>(
            FeeSelectorUM.Error(GetFeeError.UnknownError, isHidden = true),
        )

        override val forceUpdateState = MutableSharedFlow<FeeSelectorUM>()

        /** Outlives the fee selector, which is dismissed while an edited amount is quoted again. */
        var isSmartGasPicked: Boolean? = null

        /**
         * Resolves the `swapData` to hand to [SwapInteractor.loadSwapFee] for the native (non-gasless)
         * fee load. A DEX/DEX_BRIDGE provider whose quote returned `txType=SEND` (swap-xyz native
         * transfer) re-routes to the CEX-style flow without DEX swapData → returns `null`. A real DEX
         * quote without resolved swapData is an error.
         */
        private fun resolveDexSwapDataForFee(
            quoteState: SwapState.QuotesLoadedState,
        ): Either<GetFeeError, SwapDataModel?> {
            return when (quoteState.swapProvider.type) {
                ExchangeProviderType.DEX, ExchangeProviderType.DEX_BRIDGE -> {
                    if (quoteState.txType == ExpressTxType.SEND) {
                        Either.Right(null)
                    } else {
                        quoteState.swapDataModel?.let { Either.Right(it) }
                            ?: Either.Left(GetFeeError.UnknownError)
                    }
                }
                ExchangeProviderType.CEX -> Either.Right(null)
            }
        }

        override suspend fun loadFee(): Either<GetFeeError, TransactionFee> = flowAnalyticsTracker.traceFeeLoad(
            providerType = dataState.selectedProvider?.type?.name,
            feeToken = SwapEvents.FeeTokenKind.COIN,
            load = ::loadCoinFee,
        )

        private suspend fun loadCoinFee(): Either<GetFeeError, TransactionFee> {
            val fromSwapCurrencyStatus =
                dataState.fromSwapCurrencyStatus ?: return Either.Left(GetFeeError.UnknownError)
            val isFeePaidOnlyInAccountToken = fromSwapCurrencyStatus.account is Account.Money
            if (isFeePaidOnlyInAccountToken) return Either.Left(GetFeeError.UnknownError)
            val toSwapCurrencyStatus =
                dataState.toSwapCurrencyStatus ?: return Either.Left(GetFeeError.UnknownError)
            val amount = lastAmount.value.parseBigDecimalOrNull() ?: return Either.Left(GetFeeError.UnknownError)

            val shouldTransferInsteadOfSwap = shouldTransfer(
                fromSwapCurrencyStatus.currency,
                toSwapCurrencyStatus.currency,
            )
            return if (shouldTransferInsteadOfSwap) {
                swapTransferInteractor.loadFee(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    fromTokenAmount = amount,
                ).onLeft {
                    TangemLogger.e("loadFee[transfer]: Failed to load fee with error $it")
                }.onRight {
                    TangemLogger.e("loadFee[transfer]: Fee loaded successfully")
                }
            } else {
                loadSwapModeFee(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    amount = amount,
                )
            }
        }

        private suspend fun loadSwapModeFee(
            fromSwapCurrencyStatus: SwapCurrencyStatus,
            toSwapCurrencyStatus: SwapCurrencyStatus,
            amount: BigDecimal,
        ): Either<GetFeeError, TransactionFee> {
            val quoteState = dataState.getCurrentLoadedSwapState() ?: return Either.Left(GetFeeError.UnknownError)

            if (isPermissionNotificationShown()) {
                TangemLogger.e("loadFee: Permission notification is shown, cannot load fee")
                return Either.Left(GetFeeError.UnknownError)
            }

            val swapAmount = feeAmount(
                quoteState = quoteState,
                enteredAmount = amount,
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
            )
            val swapDataForCall = resolveDexSwapDataForFee(quoteState)
                .getOrElse { return Either.Left(it) }

            val integratedSettings = quoteState.permissionState as? PermissionDataState.PermissionSettings

            return swapInteractor.loadSwapFee(
                quotesLoadedState = quoteState,
                fromStatus = fromSwapCurrencyStatus,
                toStatus = toSwapCurrencyStatus,
                amount = swapAmount,
                swapData = swapDataForCall,
                selectedFeeToken = null,
                isGasless = false,
                txType = quoteState.txType,
            ).map { swapFee ->
                when (val res = swapFee.transactionFeeResult) {
                    is TransactionFeeResult.LoadedExtended -> res.fee.transactionFee
                    is TransactionFeeResult.Loaded -> res.fee
                }
            }.onLeft {
                TangemLogger.e("loadFee: Failed to load fee with error $it")
            }.flatMap { swapTxFee ->
                if (integratedSettings != null) {
                    // Get fee & tx data for integrated approval case
                    loadAndStoreIntegratedApproval(
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        quoteState = quoteState,
                        permissionSettings = integratedSettings,
                        approvalAmount = swapAmount.value,
                        swapTxFee = swapTxFee,
                    )
                } else {
                    Either.Right(swapTxFee)
                }
            }
        }

        override suspend fun loadFeeExtended(
            selectedToken: CryptoCurrencyStatus?,
        ): Either<GetFeeError, TransactionFeeExtended> = flowAnalyticsTracker.traceFeeLoad(
            providerType = dataState.selectedProvider?.type?.name,
            feeToken = selectedToken?.currency.toFeeTokenKind(),
            isFallback = { it is GetFeeError.GaslessError.NetworkIsNotSupported },
        ) {
            loadFeeExtendedFor(selectedToken)
        }

        private suspend fun loadFeeExtendedFor(
            selectedToken: CryptoCurrencyStatus?,
        ): Either<GetFeeError, TransactionFeeExtended> {
            val fromSwapCurrencyStatus =
                dataState.fromSwapCurrencyStatus ?: return Either.Left(GetFeeError.UnknownError)
            val toSwapCurrencyStatus =
                dataState.toSwapCurrencyStatus ?: return Either.Left(GetFeeError.UnknownError)
            val amount = lastAmount.value.parseBigDecimalOrNull() ?: return Either.Left(GetFeeError.UnknownError)

            val shouldTransferInsteadOfSwap = shouldTransfer(
                fromSwapCurrencyStatus.currency,
                toSwapCurrencyStatus.currency,
            )
            if (shouldTransferInsteadOfSwap) {
                return swapTransferInteractor.loadFeeExtended(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    fromTokenAmount = amount,
                    selectedToken = selectedToken,
                )
            } else {
                val quoteState = dataState.getCurrentLoadedSwapState() ?: return Either.Left(GetFeeError.UnknownError)

                if (isPermissionNotificationShown()) {
                    return Either.Left(GetFeeError.UnknownError)
                }

                val swapAmount = feeAmount(
                    quoteState = quoteState,
                    enteredAmount = amount,
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                )

                // swap-xyz native transfers (txType=SEND) re-route to the CEX-style flow, so they take the CEX
                // fee path.
                val swapDataForCall = when (quoteState.swapProvider.type) {
                    ExchangeProviderType.DEX, ExchangeProviderType.DEX_BRIDGE -> {
                        if (quoteState.txType == ExpressTxType.SEND) {
                            null
                        } else if (isGaslessDexSwap(fromSwapCurrencyStatus)) {
                            quoteState.swapDataModel ?: return Either.Left(GetFeeError.UnknownError)
                        } else {
                            return Either.Left(GetFeeError.GaslessError.NetworkIsNotSupported)
                        }
                    }
                    ExchangeProviderType.CEX -> null
                }

                return swapInteractor.loadSwapFee(
                    quotesLoadedState = quoteState,
                    fromStatus = fromSwapCurrencyStatus,
                    toStatus = toSwapCurrencyStatus,
                    amount = swapAmount,
                    swapData = swapDataForCall,
                    selectedFeeToken = selectedToken,
                    isGasless = true,
                    txType = quoteState.txType,
                ).map { swapFee ->
                    // The fee selector block consumes TransactionFeeExtended; build one when
                    // `transactionFeeResult` is LoadedExtended, else wrap the native fee in a
                    // pass-through TransactionFeeExtended for compatibility with the block API.
                    when (val res = swapFee.transactionFeeResult) {
                        is TransactionFeeResult.LoadedExtended -> res.fee
                        is TransactionFeeResult.Loaded -> TransactionFeeExtended(
                            transactionFee = res.fee,
                            feeTokenId = swapFee.selectedFeeToken.currency.id,
                            nativeFee = res.fee,
                        )
                    }
                }.flatMap { feeExtended ->
                    addIntegratedApprovalFee(
                        feeExtended = feeExtended,
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        quoteState = quoteState,
                        approvalAmount = swapAmount.value,
                    )
                }
            }
        }

        /** DEX: the quoted amount its swap data was built for. CEX-like: the entered amount, as in Send. */
        private fun feeAmount(
            quoteState: SwapState.QuotesLoadedState,
            enteredAmount: BigDecimal,
            fromSwapCurrencyStatus: SwapCurrencyStatus,
        ): SwapAmount {
            val isDexQuote = quoteState.quoteFlow == ResolvedFlow.DexLike
            return if (swapFeatureToggles.isMaxFeeCoverageEnabled && isDexQuote) {
                quoteState.fromTokenInfo.tokenAmount
            } else {
                SwapAmount(enteredAmount, fromSwapCurrencyStatus.currency.decimals)
            }
        }

        private suspend fun addIntegratedApprovalFee(
            feeExtended: TransactionFeeExtended,
            fromSwapCurrencyStatus: SwapCurrencyStatus,
            quoteState: SwapState.QuotesLoadedState,
            approvalAmount: BigDecimal,
        ): Either<GetFeeError, TransactionFeeExtended> {
            val permissionSettings = quoteState.permissionState as? PermissionDataState.PermissionSettings
            // A gasless fee already carries the approve inside its batch.
            if (permissionSettings == null || feeExtended.isGasless) return feeExtended.right()

            return loadAndStoreIntegratedApproval(
                fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                quoteState = quoteState,
                permissionSettings = permissionSettings,
                approvalAmount = approvalAmount,
                swapTxFee = feeExtended.transactionFee,
            ).map { combinedFee -> feeExtended.copy(transactionFee = combinedFee, nativeFee = combinedFee) }
        }

        override suspend fun loadSponsoredFee(userPaidFee: TransactionFee): SponsoredFeeAvailability {
            val quoteState = dataState.getCurrentLoadedSwapState() ?: return SponsoredFeeAvailability.Unavailable
            return swapInteractor.getSponsoredFeeAvailability(
                state = quoteState,
                userPaidFee = userPaidFee.normal.amount.value ?: BigDecimal.ZERO,
                lastReducedBalanceBy = lastReducedBalanceBy.value,
                enteredAmount = enteredSwapAmount(),
            )
        }

        override fun onResult(newState: FeeSelectorUM) {
            if (newState is FeeSelectorUM.Error && newState.error is GetFeeError.EstimateOverrideError &&
                dataState.lastLoadedSwapStates.isEmpty()
            ) {
                return
            }

            if (isSourceAmountBeforeReceiveTokenEnabled) feeQuoteUpdateJob.cancel()
            state.value = newState
            rememberSponsoredFeePick(newState)

            val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return
            val toSwapCurrencyStatus = dataState.toSwapCurrencyStatus ?: return

            if (newState is FeeSelectorUM.Error) {
                handleFeeError(
                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                    toSwapCurrencyStatus = toSwapCurrencyStatus,
                    feeError = newState,
                )
            } else {
                // Transfer mode has its own fee pipeline and doesn't use swap quotes.
                val shouldTransferInsteadOfSwap = shouldTransfer(
                    fromSwapCurrencyStatus.currency,
                    toSwapCurrencyStatus.currency,
                )
                if (shouldTransferInsteadOfSwap) {
                    refreshTransferUIStateIfNeeded(
                        feePaidCryptoCurrencyStatus = getSelectedSwapFee()?.selectedFeeToken,
                        fee = (newState as? FeeSelectorUM.Content)?.selectedFeeItem?.fee,
                    )
                    return
                }

                applyFeeToCurrentQuote(fromSwapCurrencyStatus, toSwapCurrencyStatus)
            }
        }

        private fun rememberSponsoredFeePick(newState: FeeSelectorUM) {
            val feeExtraInfo = (newState as? FeeSelectorUM.Content)?.feeExtraInfo ?: return
            if (feeExtraInfo.isFeeTokenSelectedByUser) {
                isSmartGasPicked = feeExtraInfo.sponsoredFee.isSmartGasPickedByUser
            }
        }

        private fun applyFeeToCurrentQuote(from: SwapCurrencyStatus, to: SwapCurrencyStatus) {
            val amount = dataState.amount ?: return
            val quoteState = dataState.getCurrentLoadedSwapState() ?: return
            val swapFee = getSelectedSwapFee() ?: return
            val reduceBalanceBy = lastReducedBalanceBy.value

            modelScope.launch {
                val patchedState = withContext(dispatchers.default) {
                    swapInteractor.applySwapFee(
                        state = quoteState,
                        fee = swapFee,
                        lastReducedBalanceBy = reduceBalanceBy,
                        enteredAmount = enteredSwapAmount(),
                    )
                }
                if (dataState.amount != amount || dataState.getCurrentLoadedSwapState() !== quoteState) return@launch

                dataState = dataState.copy(
                    lastLoadedSwapStates = dataState.lastLoadedSwapStates + (quoteState.swapProvider to patchedState),
                    feePaidCryptoCurrency = swapFee.selectedFeeToken,
                )
                if (requoteIfFeeAdjustedAmountChanged(patchedState)) return@launch
                setupLoadedState(
                    provider = quoteState.swapProvider,
                    state = patchedState,
                    fromSwapCurrencyStatus = from,
                    toSwapCurrencyStatus = to,
                )
            }.saveIn(feeQuoteUpdateJob)
        }

        override fun choosingInProgress(updatedState: Boolean) {
            // The selector also reports "not choosing" on every fee load, not only when its sheet closes
            val wasChoosing = isFeeChoosingInProgress
            isFeeChoosingInProgress = updatedState
            // We shouldn't load quotes while user is choosing fee
            if (updatedState) {
                feeOnChoosingStart = selectedFeeValue()
                singleTaskScheduler.cancelTask()
            } else {
                val feeOnStart = feeOnChoosingStart
                val feeNow = selectedFeeValue()
                val isFeeChanged = wasChoosing && feeOnStart != null && feeNow != null &&
                    feeNow.compareTo(feeOnStart) != 0
                if (!isFeeChanged || !resetFeeAdjustedRequestIfAny()) {
                    singleTaskScheduler.resumeLastTask(modelScope)
                }
            }
        }

        private fun selectedFeeValue(): BigDecimal? =
            (state.value as? FeeSelectorUM.Content)?.selectedFeeItem?.fee?.amount?.value

        private fun isPermissionNotificationShown(): Boolean {
            val permissionState = dataState.getCurrentLoadedSwapState()?.permissionState
            val isApprovalIntegrated = permissionState is PermissionDataState.PermissionSettings
            return permissionState != null && permissionState !is PermissionDataState.Empty && !isApprovalIntegrated
        }

        private fun handleFeeError(
            fromSwapCurrencyStatus: SwapCurrencyStatus,
            toSwapCurrencyStatus: SwapCurrencyStatus,
            feeError: FeeSelectorUM.Error,
        ) {
            val error = feeError.error
            if (error is GetFeeError.EstimateOverrideError) {
                analyticsEventHandler.send(
                    SwapEvents.ApproveGasOverrideError(
                        fromTokenSymbol = error.tokenSymbol,
                        fromTokenBlockchain = error.blockchain,
                        rpcProvider = error.rpcProvider,
                        error = error.error,
                    ),
                )
                val (provider, swapState) = updateLoadedQuotes(
                    dataState.lastLoadedSwapStates.mapValues { (_, state) ->
                        if (state is SwapState.QuotesLoadedState) {
                            val permissionState = state.permissionState
                            if (permissionState is PermissionDataState.PermissionSettings) {
                                swapInteractor.integratedApprovalFallback(
                                    fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                                    spenderAddress = permissionState.spenderAddress,
                                )
                                state.copy(
                                    integratedApprovalData = null,
                                    permissionState = PermissionDataState.PermissionRequired(
                                        isResetApproval = false,
                                        spenderAddress = permissionState.spenderAddress,
                                    ),
                                )
                            } else {
                                state
                            }
                        } else {
                            state
                        }
                    },
                )
                modelScope.launch {
                    setupLoadedState(
                        provider = provider,
                        state = swapState,
                        fromSwapCurrencyStatus = fromSwapCurrencyStatus,
                        toSwapCurrencyStatus = toSwapCurrencyStatus,
                    )
                }.saveIn(feeQuoteUpdateJob)
            } else {
                TangemLogger.e("loadFee: ${feeError.error}, isHidden = true")
                refreshTransferUIStateIfNeeded()
                val quoteModel = dataState.getCurrentLoadedSwapState() ?: return
                modelScope.launch {
                    val feeCryptoCurrencyStatus = dataState.feePaidCryptoCurrency
                    uiState = stateBuilder.createFeeErrorState(
                        uiStateHolder = uiState,
                        quoteModel = quoteModel,
                        feeCryptoCurrencyStatus = feeCryptoCurrencyStatus,
                        feeError = feeError.error,
                        isFeeCurrencyInStack = isFeeCurrencyInStack(quoteModel, feeCryptoCurrencyStatus),
                    )
                    forceUpdateState.emit(feeError.copy(isHidden = true))
                }.saveIn(feeQuoteUpdateJob)
            }
        }
    }

    private fun isGaslessDexSwap(fromSwapCurrencyStatus: SwapCurrencyStatus): Boolean =
        isTronGaslessDexSwap(fromSwapCurrencyStatus) || isEvmGaslessDexSwap(fromSwapCurrencyStatus)

    private fun isTronGaslessDexSwap(fromSwapCurrencyStatus: SwapCurrencyStatus): Boolean =
        isTron(fromSwapCurrencyStatus.currency.network.rawId)

    private fun isEvmGaslessDexSwap(fromSwapCurrencyStatus: SwapCurrencyStatus): Boolean =
        isEvmGaslessFeeSupportedForNetwork(fromSwapCurrencyStatus.currency.network)

    /**
     * Loads the approval transaction + its fee, stores both on the current
     * [SwapState.QuotesLoadedState] as [IntegratedApprovalData], and returns the *combined*
     * [TransactionFee] (approve + swap, per bucket) for the fee selector to render.
     *
     * The user sees a single fee number that already includes the approval cost. At submission
     * time `onSwapClick` reads the stored [IntegratedApprovalData] back from
     * `lastLoadedSwapStates` and sends both txs in a single DEFAULT-mode batch.
     */
    private suspend fun loadAndStoreIntegratedApproval(
        fromSwapCurrencyStatus: SwapCurrencyStatus,
        quoteState: SwapState.QuotesLoadedState,
        permissionSettings: PermissionDataState.PermissionSettings,
        approvalAmount: BigDecimal,
        swapTxFee: TransactionFee,
    ): Either<GetFeeError, TransactionFee> {
        return swapInteractor.loadIntegratedApprovalData(
            fromStatus = fromSwapCurrencyStatus,
            spenderAddress = permissionSettings.spenderAddress,
            approveType = permissionSettings.type,
            approvalAmount = approvalAmount,
        ).onLeft {
            TangemLogger.e("loadAndStoreIntegratedApproval: failed: $it")
        }.map { integratedApprovalData ->
            val selectedProvider = quoteState.swapProvider
            val updatedState = quoteState.copy(integratedApprovalData = integratedApprovalData)
            dataState = dataState.copy(
                lastLoadedSwapStates = dataState.lastLoadedSwapStates.toMutableMap().apply {
                    put(selectedProvider, updatedState)
                },
            )
            combineTransactionFees(integratedApprovalData.approvalFee, swapTxFee)
        }
    }

    internal fun getSelectApprovalTypeParams(provider: SwapProvider): SelectApprovalTypeComponent.Params? {
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return null
        val swapState = dataState.lastLoadedSwapStates[provider] as? SwapState.QuotesLoadedState ?: return null
        val permissionState = swapState.permissionState as? PermissionDataState.PermissionSettings ?: return null
        val approvalType = permissionState.type

        return SelectApprovalTypeComponent.Params(
            userWalletId = params.userWalletId,
            cryptoCurrencyStatus = fromSwapCurrencyStatus.status,
            initialApproveType = approvalType,
            amountFooter = dexApprovalSubtitle(),
            spenderAddress = permissionState.spenderAddress,
            callback = approvalSelectorCallback,
        )
    }

    internal fun getApprovalParams(): GiveApprovalComponent.Params? {
        val permissionState = uiState.permissionUM as? SwapPermissionUM.PermissionRequired ?: return null
        val fromSwapCurrencyStatus = dataState.fromSwapCurrencyStatus ?: return null
        val feeCryptoCurrency = dataState.feePaidCryptoCurrency ?: return null
        val isHoldToConfirm = fromSwapCurrencyStatus.userWallet.isHotWallet

        return GiveApprovalComponent.Params(
            userWalletId = params.userWalletId,
            cryptoCurrencyStatus = fromSwapCurrencyStatus.status,
            feeCryptoCurrencyStatus = feeCryptoCurrency,
            amount = dataState.amount.orEmpty(),
            spenderAddress = permissionState.spenderAddress,
            amountFooter = if (permissionState.isResetApproval) {
                resourceReference(R.string.update_approval_permission_subtitle)
            } else {
                dexApprovalSubtitle()
            },
            feeFooter = resourceReference(R.string.swap_give_permission_fee_footer),
            isResetApproval = permissionState.isResetApproval,
            isHoldToConfirm = isHoldToConfirm,
            isTronGaslessSupported = isTron(fromSwapCurrencyStatus.currency.network.rawId),
            callback = approvalFullCallback,
        )
    }

    // The approval sheet appends its own "Learn more" link, so the string's link placeholder stays empty.
    private fun dexApprovalSubtitle() = resourceReference(
        id = R.string.give_permission_swap_subtitle_v2,
        formatArgs = wrappedList(""),
    )

    private companion object {
        const val INITIAL_AMOUNT = ""
        const val FIAT_DECIMALS = 2
        const val UPDATE_DELAY = 10000L
        const val DEBOUNCE_AMOUNT_DELAY = 1000L
        const val UPDATE_BALANCE_DELAY_MILLIS = 11000L
        const val SWAP_IN_PROGRESS_DELAY = 200L
        const val CHANGELLY_PROVIDER_ID = "changelly"
    }
}