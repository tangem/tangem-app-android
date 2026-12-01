package com.tangem.feature.swap.model

import arrow.core.right
import com.tangem.common.ui.bottomsheet.permission.state.ApproveType
import com.tangem.common.ui.backup.BackupErrorWarningSender
import com.tangem.core.analytics.api.AnalyticsErrorHandler
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.account.status.supplier.MultiAccountStatusListSupplier
import com.tangem.domain.account.status.supplier.SingleAccountStatusSupplier
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.account.status.usecase.GetFeePaidCryptoCurrencyStatusSyncUseCase
import com.tangem.domain.account.status.usecase.IsAccountsModeEnabledUseCase
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.usecase.WithdrawFromCollectiblesVaultUseCase
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SaveBlockchainErrorUseCase
import com.tangem.domain.feedback.FeedbackFeatureToggles
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.pay.PaySupportRouting
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.usecase.recents.RecordTokenTransferFromSwapUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionTopUpMinimumUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionDepositCurrencyStatusesUseCase
import com.tangem.domain.polymarket.PolymarketCollateralCurrencyFactory
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusFetcher
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.flow.PredictionWithdrawalTracker
import com.tangem.domain.polymarket.interactor.SubmitPredictionWithdrawalInteractor
import com.tangem.domain.polymarket.model.PredictionWithdrawDestination
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionWithdrawDestinationsUseCase
import com.tangem.domain.quotes.GetCurrencyUSDQuoteUseCase
import com.tangem.domain.quotes.IsHighNetworkFeeUseCase
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.settings.usercountry.models.UserCountry
import com.tangem.domain.stories.ShouldShowStoriesInteractor
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.swap.usecase.CalculateAmountUseCase
import com.tangem.domain.tangempay.GetTangemPayCustomerIdUseCase
import com.tangem.domain.tangempay.TangemPayWithdrawWithSwapUseCase
import com.tangem.domain.tokens.GetMinimumTransactionAmountSyncUseCase
import com.tangem.domain.account.status.utils.BalanceContributionsRefresher
import com.tangem.domain.tokens.UpdateDelayedNetworkStatusUseCase
import com.tangem.domain.transaction.usecase.gasless.IsEvmGaslessFeeSupportedForNetwork
import com.tangem.domain.txhistory.usecase.GetExplorerTransactionUrlUseCase
import com.tangem.feature.swap.domain.GetSwapUiModeUseCase
import com.tangem.feature.swap.domain.SetSwapUiModeUseCase
import com.tangem.feature.swap.domain.AllowPermissionsHandler
import com.tangem.feature.swap.domain.SwapInteractor
import com.tangem.feature.swap.domain.account.AccountUnderlyingCurrencies
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.IntegratedApprovalData
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.transfer.SwapTransferInteractor
import com.tangem.feature.swap.ui.transfer.SwapTransferStateBuilder
import com.tangem.features.swap.SwapFeatureToggles
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenBridge
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.features.send.api.subcomponents.feeSelector.FeeSelectorReloadTrigger
import com.tangem.features.swap.SwapComponent
import com.tangem.domain.txhistory.fetcher.AppTxHistoryFetcher
import com.tangem.features.txhistory.entity.TxHistoryContentUpdateEmitter
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Shared test infrastructure for [SwapModel] unit tests.
 *
 * Wires every constructor dependency as a relaxed MockK and stubs the init-block calls so that
 * constructing the model has no observable side effects. See `swap-model-test-plan.md` for details.
 */
internal abstract class SwapModelTestBase {

    protected val router: Router = mockk(relaxed = true)
    protected val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    protected val analyticsErrorEventHandler: AnalyticsErrorHandler = mockk(relaxed = true)
    protected val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk(relaxed = true)
    protected val updateDelayedCurrencyStatusUseCase: UpdateDelayedNetworkStatusUseCase = mockk(relaxed = true)
    protected val balanceContributionsRefresher: BalanceContributionsRefresher = mockk(relaxed = true)
    protected val getFeePaidCryptoCurrencyStatusSyncUseCase: GetFeePaidCryptoCurrencyStatusSyncUseCase =
        mockk(relaxed = true)
    protected val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk(relaxed = true)
    protected val saveBlockchainErrorUseCase: SaveBlockchainErrorUseCase = mockk(relaxed = true)
    protected val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    protected val feedbackFeatureToggles: FeedbackFeatureToggles = mockk(relaxed = true)
    protected val swapFeatureToggles: SwapFeatureToggles = mockk(relaxed = true)
    protected val getMinimumTransactionAmountSyncUseCase: GetMinimumTransactionAmountSyncUseCase =
        mockk(relaxed = true)
    protected val getExplorerTransactionUrlUseCase: GetExplorerTransactionUrlUseCase = mockk(relaxed = true)
    protected val shouldShowStoriesInteractor: ShouldShowStoriesInteractor = mockk(relaxed = true)
    protected val isAccountsModeEnabledUseCase: IsAccountsModeEnabledUseCase = mockk(relaxed = true)
    protected val swapInteractor: SwapInteractor = mockk(relaxed = true)
    protected val swapTransferInteractor: SwapTransferInteractor = mockk(relaxed = true)
    protected val swapTransferStateBuilder: SwapTransferStateBuilder = mockk(relaxed = true)
    protected val urlOpener: UrlOpener = mockk(relaxed = true)
    protected val shareManager: ShareManager = mockk(relaxed = true)
    protected val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase = mockk(relaxed = true)
    protected val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk(relaxed = true)
    protected val tangemPayWithdrawWithSwapUseCase: TangemPayWithdrawWithSwapUseCase = mockk(relaxed = true)
    protected val isEvmGaslessFeeSupportedForNetwork: IsEvmGaslessFeeSupportedForNetwork = mockk(relaxed = true)
    protected val feeSelectorReloadTrigger: FeeSelectorReloadTrigger = mockk(relaxed = true)
    protected val getTangemPayCustomerIdUseCase: GetTangemPayCustomerIdUseCase = mockk(relaxed = true)
    protected val appsFlyerRepository: AppsFlyerRepository = mockk(relaxed = true)
    protected val messageSender: UiMessageSender = mockk(relaxed = true)
    protected val initialCurrenciesResolver: InitialCurrenciesResolver = mockk(relaxed = true)
    protected val accountUnderlyingCurrencies: AccountUnderlyingCurrencies = mockk(relaxed = true)
    protected val multiAccountStatusListSupplier: MultiAccountStatusListSupplier = mockk(relaxed = true)
    protected val singleAccountStatusSupplier: SingleAccountStatusSupplier = mockk(relaxed = true)
    protected val getPredictionWithdrawDestinationsUseCase: GetPredictionWithdrawDestinationsUseCase =
        mockk(relaxed = true)
    protected val polymarketCollateralCurrencyFactory: PolymarketCollateralCurrencyFactory = mockk()
    protected val submitPredictionWithdrawalInteractor: SubmitPredictionWithdrawalInteractor = mockk(relaxed = true)
    protected val withdrawFromCollectiblesVaultUseCase: WithdrawFromCollectiblesVaultUseCase = mockk(relaxed = true)
    protected val predictionWithdrawalTracker: PredictionWithdrawalTracker = mockk(relaxUnitFun = true)
    protected val predictionWithdrawalStore: PredictionWithdrawalStore = mockk {
        coEvery { this@mockk.get(any()) } returns null
    }
    protected val predictionFundingWindow: PredictionFundingWindow = mockk(relaxUnitFun = true)
    protected val derivePolymarketAddressesUseCase: DerivePolymarketAddressesUseCase = mockk(relaxed = true)
    protected val polymarketWalletRelinker: PolymarketWalletRelinker = mockk(relaxed = true)
    protected val allowPermissionsHandler: AllowPermissionsHandler = mockk(relaxed = true)
    protected val getSwapUiModeUseCase: GetSwapUiModeUseCase = mockk(relaxed = true)
    protected val setSwapUiModeUseCase: SetSwapUiModeUseCase = mockk(relaxed = true)
    protected val calculateAmountUseCase: CalculateAmountUseCase = mockk(relaxed = true)
    protected val isHighNetworkFeeUseCase: IsHighNetworkFeeUseCase = mockk(relaxed = true)
    protected val getCurrencyUSDQuoteUseCase: GetCurrencyUSDQuoteUseCase = mockk(relaxed = true)
    protected val recordTokenTransferFromSwapUseCase: RecordTokenTransferFromSwapUseCase = mockk(relaxed = true)
    protected val getPredictionTopUpMinimumUseCase: GetPredictionTopUpMinimumUseCase = mockk {
        coEvery { this@mockk(any(), any()) } returns null
    }
    protected val getPredictionDepositCurrencyStatusesUseCase: GetPredictionDepositCurrencyStatusesUseCase = mockk {
        coEvery { this@mockk(any()) } returns emptyList()
    }
    protected val collectiblesAccountStatusFetcher: CollectiblesAccountStatusFetcher = mockk {
        coEvery { this@mockk(any()) } returns Unit.right()
    }
    protected val moneyAccountStatusFetcher: MoneyAccountStatusFetcher = mockk {
        coEvery { this@mockk(any<MoneyAccountStatusFetcher.Params>()) } returns Unit.right()
    }
    protected val txHistoryContentUpdateEmitter: TxHistoryContentUpdateEmitter = mockk(relaxUnitFun = true)
    protected val appTxHistoryFetcher: AppTxHistoryFetcher = mockk(relaxUnitFun = true)
    protected val backupErrorWarningSender: BackupErrorWarningSender = mockk {
        every { forWallet(any(), any(), any(), any(), any()) } answers { lastArg<() -> Unit>().invoke() }
    }

    private val chooseTokenBridgeFactory: ChooseTokenBridge.Factory = mockk(relaxed = true)
    private val getUserCountryUseCase: GetUserCountryUseCase = mockk(relaxed = true)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk(relaxed = true)

    protected val userWalletId = UserWalletId(stringValue = "0123456789ABCDEF")

    /** Stubs init-block calls so [createModel] has no side effects. Call from `@BeforeEach`. */
    protected fun setUpBase() {
        // Each call gets its own mock echoing back the `settings` it was created with (so
        // `chooseFromTokenBridge.settings` / `chooseToTokenBridge.settings` reflect what SwapModel
        // actually passed) and a real MutableStateFlow for `tokenFilter` (so a predicate SwapModel
        // writes into it can be read back by tests).
        every { chooseTokenBridgeFactory.create(any(), any(), any()) } answers {
            val passedSettings = secondArg<ChooseTokenBridge.Settings>()
            mockk<ChooseTokenBridge>(relaxed = true) {
                every { settings } returns passedSettings
                every { onCurrencyChosen } returns Channel()
                every { onClose } returns Channel()
                every { tokenFilter } returns MutableStateFlow { _: AccountStatus, _: CryptoCurrencyStatus -> true }
            }
        }

        every { getUserCountryUseCase.invokeSync() } returns UserCountry.Other("US").right()
        every { getBalanceHidingSettingsUseCase.invoke() } returns emptyFlow()
        coEvery { isAccountsModeEnabledUseCase.invokeSync() } returns false
        coEvery { shouldShowStoriesInteractor.invokeSync(any()) } returns false
        coEvery {
            initialCurrenciesResolver.invoke(
                userWalletId = any(),
                initialCryptoCurrency = any(),
                swapCurrencyPosition = any(),
                accountFlow = any(),
                initialToCryptoCurrency = any(),
            )
        } returns (null to null)
        every { getSelectedAppCurrencyUseCase.invoke() } returns emptyFlow()
        coEvery { getPredictionWithdrawDestinationsUseCase(any()) } returns
            emptyMap<CryptoCurrency.ID, PredictionWithdrawDestination>().right()
        every { polymarketCollateralCurrencyFactory.createDepositTarget() } returns usdcPolygonToken()
        // Unstubbed, a relaxed mock would fabricate a nested SwapCurrencyStatus/Account chain instead of
        // echoing the real fromSwapCurrencyStatus, which can trip Account-type checks (e.g. isTangemPayWithdrawal).
        every {
            swapInteractor.extractFromSwapCurrencyFromPair(
                pair = any(),
                fromSwapCurrencyStatus = any(),
                toSwapCurrencyStatus = any(),
            )
        } answers { secondArg() }
    }

    protected fun usdcPolygonToken(): CryptoCurrency.Token {
        val id: CryptoCurrency.ID = mockk {
            every { rawCurrencyId } returns CryptoCurrency.RawID("usd-coin")
        }
        return mockk(relaxed = true) {
            every { this@mockk.id } returns id
            every { network } returns mockk(relaxed = true) { every { rawId } returns "polygon-pos" }
            every { contractAddress } returns PolymarketContracts.USDC_TOKEN_ADDRESS
            every { decimals } returns 6
            every { name } returns "USDC"
            every { symbol } returns "USDC"
            every { iconUrl } returns null
        }
    }

    protected fun createParams(
        fromCryptoCurrency: CryptoCurrency? = null,
        toCryptoCurrency: CryptoCurrency? = null,
        fromCurrencyPosition: SwapComponent.Params.CurrencyPosition = SwapComponent.Params.CurrencyPosition.ANY,
        fromAmount: java.math.BigDecimal? = null,
        providerId: String? = null,
        accountFlow: AccountFlow? = null,
        intentId: String? = null,
    ): SwapComponent.Params = SwapComponent.Params(
        userWalletId = userWalletId,
        fromCryptoCurrency = fromCryptoCurrency,
        screenSource = "Test",
        fromCurrencyPosition = fromCurrencyPosition,
        accountFlow = accountFlow,
        toCryptoCurrency = toCryptoCurrency,
        fromAmount = fromAmount,
        providerId = providerId,
        intentId = intentId,
    )

    @Suppress("LongMethod")
    protected fun createModel(
        params: SwapComponent.Params = createParams(),
        accountFlow: AccountFlow? = null,
        dispatchers: CoroutineDispatcherProvider = TestingCoroutineDispatcherProvider(),
        swapTransferStateBuilder: SwapTransferStateBuilder = this.swapTransferStateBuilder,
    ): SwapModel = SwapModel(
        paramsContainer = MutableParamsContainer(
            if (accountFlow != null) createParams(accountFlow = accountFlow) else params,
        ),
        getUserCountryUseCase = getUserCountryUseCase,
        getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
        chooseTokenBridgeFactory = chooseTokenBridgeFactory,
        router = router,
        dispatchers = dispatchers,
        analyticsEventHandler = analyticsEventHandler,
        analyticsErrorEventHandler = analyticsErrorEventHandler,
        getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
        updateDelayedCurrencyStatusUseCase = updateDelayedCurrencyStatusUseCase,
        balanceContributionsRefresher = balanceContributionsRefresher,
        getFeePaidCryptoCurrencyStatusSyncUseCase = getFeePaidCryptoCurrencyStatusSyncUseCase,
        getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
        saveBlockchainErrorUseCase = saveBlockchainErrorUseCase,
        sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
        paySupportRouting = PaySupportRouting(featureToggles = feedbackFeatureToggles),
        getMinimumTransactionAmountSyncUseCase = getMinimumTransactionAmountSyncUseCase,
        getExplorerTransactionUrlUseCase = getExplorerTransactionUrlUseCase,
        shouldShowStoriesInteractor = shouldShowStoriesInteractor,
        isAccountsModeEnabledUseCase = isAccountsModeEnabledUseCase,
        swapInteractor = swapInteractor,
        swapTransferInteractor = swapTransferInteractor,
        swapTransferStateBuilder = swapTransferStateBuilder,
        urlOpener = urlOpener,
        shareManager = shareManager,
        getAccountCurrencyStatusUseCase = getAccountCurrencyStatusUseCase,
        paymentAccountStatusSupplier = paymentAccountStatusSupplier,
        tangemPayWithdrawWithSwapUseCase = tangemPayWithdrawWithSwapUseCase,
        isEvmGaslessFeeSupportedForNetwork = isEvmGaslessFeeSupportedForNetwork,
        feeSelectorReloadTrigger = feeSelectorReloadTrigger,
        getTangemPayCustomerIdUseCase = getTangemPayCustomerIdUseCase,
        appsFlyerRepository = appsFlyerRepository,
        messageSender = messageSender,
        initialCurrenciesResolver = initialCurrenciesResolver,
        accountUnderlyingCurrencies = accountUnderlyingCurrencies,
        multiAccountStatusListSupplier = multiAccountStatusListSupplier,
        singleAccountStatusSupplier = singleAccountStatusSupplier,
        getPredictionWithdrawDestinationsUseCase = getPredictionWithdrawDestinationsUseCase,
        polymarketCollateralCurrencyFactory = polymarketCollateralCurrencyFactory,
        submitPredictionWithdrawalInteractor = submitPredictionWithdrawalInteractor,
        withdrawFromCollectiblesVaultUseCase = withdrawFromCollectiblesVaultUseCase,
        predictionWithdrawalTracker = predictionWithdrawalTracker,
        predictionWithdrawalStore = predictionWithdrawalStore,
        predictionFundingWindow = predictionFundingWindow,
        derivePolymarketAddressesUseCase = derivePolymarketAddressesUseCase,
        allowPermissionsHandler = allowPermissionsHandler,
        swapFeatureToggles = swapFeatureToggles,
        getSwapUiModeUseCase = getSwapUiModeUseCase,
        setSwapUiModeUseCase = setSwapUiModeUseCase,
        calculateAmountUseCase = calculateAmountUseCase,
        isHighNetworkFeeUseCase = isHighNetworkFeeUseCase,
        getCurrencyUSDQuoteUseCase = getCurrencyUSDQuoteUseCase,
        recordTokenTransferFromSwapUseCase = recordTokenTransferFromSwapUseCase,
        predictionTopUpLimitsResolver = PredictionTopUpLimitsResolver(
            getPredictionTopUpMinimumUseCase = getPredictionTopUpMinimumUseCase,
            getCurrencyUSDQuoteUseCase = getCurrencyUSDQuoteUseCase,
        ),
        getPredictionDepositCurrencyStatusesUseCase = getPredictionDepositCurrencyStatusesUseCase,
        polymarketWalletRelinker = polymarketWalletRelinker,
        backupErrorWarningSender = backupErrorWarningSender,
        collectiblesAccountStatusFetcher = collectiblesAccountStatusFetcher,
        moneyAccountStatusFetcher = moneyAccountStatusFetcher,
        txHistoryContentUpdateEmitter = txHistoryContentUpdateEmitter,
        appTxHistoryFetcher = appTxHistoryFetcher,
        performanceTracer = mockk(relaxed = true),
    )

    // region builders

    protected fun swapProvider(
        id: String = "provider-1",
        name: String = "1inch",
        type: ExchangeProviderType = ExchangeProviderType.DEX,
        slippage: java.math.BigDecimal? = null,
        isCustomSlippageSupported: Boolean = false,
    ): SwapProvider = SwapProvider(
        providerId = id,
        name = name,
        type = type,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        slippage = slippage,
        isCustomSlippageSupported = isCustomSlippageSupported,
    )

    protected fun permissionSettings(
        type: ApproveType = ApproveType.LIMITED,
        spender: String = "0xSpender",
    ): PermissionDataState.PermissionSettings = PermissionDataState.PermissionSettings(
        type = type,
        spenderAddress = spender,
    )

    protected fun quotesLoadedState(
        provider: SwapProvider,
        permissionState: PermissionDataState = PermissionDataState.Empty,
        integratedApprovalData: IntegratedApprovalData? = null,
    ): SwapState.QuotesLoadedState = mockk(relaxed = true) {
        every { swapProvider } returns provider
        every { this@mockk.permissionState } returns permissionState
        every { this@mockk.integratedApprovalData } returns integratedApprovalData
        // Matcher for the copy(...) overload `handleFeeError` uses on the integrated-approval
        // fallback path: it copies `integratedApprovalData` (→ null) and `permissionState`
        // (→ PermissionRequired). Includes `integratedApprovalData` so MockK matches that call
        // and the rebuilt mock reflects the new permissionState / integratedApprovalData.
        every {
            copy(
                fromTokenInfo = any(),
                toTokenInfo = any(),
                priceImpact = any(),
                preparedSwapConfigState = any(),
                permissionState = any(),
                swapDataModel = any(),
                currencyCheck = any(),
                validationResult = any(),
                minAdaValue = any(),
                swapProvider = any(),
                integratedApprovalData = any(),
            )
        } answers {
            // `copy` arg indices follow the QuotesLoadedState primary-constructor order:
            // 0 fromTokenInfo, 1 toTokenInfo, 2 swapProvider, 3 priceImpact,
            // 4 preparedSwapConfigState, 5 permissionState, 6 swapDataModel,
            // 7 integratedApprovalData, 8 currencyCheck, 9 validationResult, 10 minAdaValue.
            quotesLoadedState(
                provider = provider,
                permissionState = arg(5),
                integratedApprovalData = arg(7),
            )
        }
    }

    protected fun swapCurrencyStatus(
        wallet: UserWallet = mockk(relaxed = true),
        status: CryptoCurrencyStatus = mockk(relaxed = true),
        currency: CryptoCurrency = mockk(relaxed = true),
        account: Account = mockk<Account.CryptoPortfolio>(relaxed = true),
    ): SwapCurrencyStatus = mockk(relaxed = true) {
        every { userWallet } returns wallet
        every { this@mockk.status } returns status
        every { this@mockk.currency } returns currency
        every { this@mockk.account } returns account
    }

    // endregion
}