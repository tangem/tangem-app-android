package com.tangem.features.polymarket.impl.placeprediction.model

import arrow.core.right
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketCollateralCurrencyFactory
import com.tangem.domain.polymarket.usecase.CheckPredictionBuyRefusalUseCase
import com.tangem.domain.polymarket.usecase.CheckPredictionSellRefusalUseCase
import com.tangem.domain.polymarket.usecase.ConfirmPreparedSessionKeySigningUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketSoccerEventUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderSigningRouteUseCase
import com.tangem.domain.polymarket.model.PredictionOrderSessionKeyWindow
import com.tangem.domain.polymarket.model.PreparedSessionKeySigning
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketReceiveSheetFactory
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.flow.PredictionAccountStatusSupplier
import com.tangem.domain.polymarket.flow.PredictionBalancePoller
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.usecase.ReportPolymarketOrderUseCase
import com.tangem.domain.polymarket.interactor.GetPolymarketBalanceInteractor
import com.tangem.domain.polymarket.interactor.RefreshPredictionDepositRequisitesInteractor
import com.tangem.domain.polymarket.interactor.SignPredictionOrderInteractor
import com.tangem.domain.polymarket.interactor.SubmitPredictionOrderInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketChainFamily
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketDepositNetwork
import com.tangem.domain.polymarket.model.PolymarketDepositRequisites
import com.tangem.domain.polymarket.model.PolymarketDepositToken
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionCollateral
import com.tangem.domain.polymarket.model.PredictionOrderFees
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderSigningRoute
import com.tangem.domain.polymarket.model.PredictionPlaceOrderResult
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import com.tangem.domain.polymarket.model.PredictionSignedOrder
import com.tangem.domain.polymarket.sessionkey.operation.PolymarketSessionKeyOperationRunner
import com.tangem.domain.polymarket.usecase.AwaitDelayedPredictionOrderUseCase
import com.tangem.domain.polymarket.usecase.ObservePredictionOrderSessionKeyWindowUseCase
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.AwaitPredictionOrderWindowEndUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketCollateralCurrencyUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketPositionUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderMarketUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderQuoteUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionPriceUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionTradingPermissionUseCase
import com.tangem.domain.polymarket.usecase.PlacePredictionOrderUseCase
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkDeclines
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkRetry
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionRoute
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PreparedPrediction
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import java.time.Duration
import java.time.Instant

internal abstract class PlacePredictionModelTestBase {

    protected val router: Router = mockk(relaxed = true)
    protected val messageSender: UiMessageSender = mockk(relaxed = true)
    protected val urlOpener: UrlOpener = mockk(relaxed = true)
    protected val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    protected val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk(relaxed = true)
    protected val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase = mockk(relaxed = true)
    protected val getEventUseCase: GetPolymarketEventUseCase = mockk()
    protected val getSoccerEventUseCase: GetPolymarketSoccerEventUseCase = mockk()
    protected val deriveAddressesUseCase: DerivePolymarketAddressesUseCase = mockk()
    protected val getBalanceInteractor: GetPolymarketBalanceInteractor = mockk()
    protected val getQuoteUseCase: GetPredictionOrderQuoteUseCase = mockk()
    protected val getPriceUseCase: GetPredictionPriceUseCase = mockk()
    protected val checkGeoblockUseCase: CheckPolymarketGeoblockUseCase = mockk()
    protected val signOrderInteractor: SignPredictionOrderInteractor = mockk()
    protected val placeOrderUseCase: PlacePredictionOrderUseCase = mockk()
    protected val awaitDelayedOrderUseCase: AwaitDelayedPredictionOrderUseCase = mockk()
    protected val getSigningRoute: GetPredictionOrderSigningRouteUseCase = mockk()
    protected val confirmPreparedSigning: ConfirmPreparedSessionKeySigningUseCase = mockk()
    protected val operationRunner: PolymarketSessionKeyOperationRunner = mockk()
    protected val featureToggles: PolymarketFeatureToggles = mockk()
    protected val sessionKeyWindow = MutableStateFlow<PredictionOrderSessionKeyWindow?>(null)
    protected val observeSessionKeyWindowUseCase: ObservePredictionOrderSessionKeyWindowUseCase = mockk()
    protected val positionsRepository: PolymarketPositionsRepository = mockk()
    protected val fundingWindow: PredictionFundingWindow = mockk(relaxed = true)
    protected val reportOrderUseCase: ReportPolymarketOrderUseCase = mockk(relaxUnitFun = true)
    protected val statusSupplier: PredictionAccountStatusSupplier = mockk()
    protected val balancePoller: PredictionBalancePoller = mockk()
    protected val getUserWalletUseCase: GetUserWalletUseCase = mockk {
        every { this@mockk(any()) } returns coldWallet().right()
    }
    protected val walletDeviceLinkRepository: WalletDeviceLinkRepository = mockk()
    protected val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    protected val refreshRequisites: RefreshPredictionDepositRequisitesInteractor = mockk()
    protected var nowMillis = START_MILLIS
    private val currentTimeProvider = CurrentTimeProvider { nowMillis }

    /** The backend's clock; a test of a crypto window ties it to its scheduler. */
    protected var serverNowMillis: () -> Long = { nowMillis }

    protected val statusFlow = MutableStateFlow<PredictionAccountStatusValue>(value = activeStatus())
    protected val awaitingFundsFlow = MutableStateFlow(false)
    protected val isBalanceHidden = MutableStateFlow(false)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk {
        every { isBalanceHidden() } returns this@PlacePredictionModelTestBase.isBalanceHidden
    }

    protected val models = mutableListOf<Model>()

    @BeforeEach
    fun setUp() {
        sessionKeyWindow.value = null
        clearMocks(
            observeSessionKeyWindowUseCase,
            router,
            urlOpener,
            messageSender,
            analyticsEventHandler,
            getEventUseCase,
            getSoccerEventUseCase,
            deriveAddressesUseCase,
            getBalanceInteractor,
            getQuoteUseCase,
            getPriceUseCase,
            checkGeoblockUseCase,
            getWalletMetaInfoUseCase,
            sendFeedbackEmailUseCase,
            signOrderInteractor,
            placeOrderUseCase,
            awaitDelayedOrderUseCase,
            getSigningRoute,
            confirmPreparedSigning,
            operationRunner,
            featureToggles,
            positionsRepository,
            fundingWindow,
            reportOrderUseCase,
            statusSupplier,
            balancePoller,
            refreshRequisites,
            walletDeviceLinkRepository,
            ensureWalletLinkedUseCase,
        )

        nowMillis = START_MILLIS
        serverNowMillis = { nowMillis }
        statusFlow.value = activeStatus()
        awaitingFundsFlow.value = false
        isBalanceHidden.value = false
        every { statusSupplier(userWalletId = USER_WALLET_ID) } returns statusFlow
        every { balancePoller.subscribe(userWalletId = any()) } returns emptyFlow()
        every { fundingWindow.isAwaitingFunds(USER_WALLET_ID) } returns awaitingFundsFlow
        coEvery { refreshRequisites(USER_WALLET_ID) } returns REQUISITES.right()

        coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createEvent().right()
        coEvery { deriveAddressesUseCase.stored(userWalletId = USER_WALLET_ID) } returns ADDRESSES
        coEvery { getBalanceInteractor(addresses = ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = BigDecimal("100"), allowances = mapOf("0xspender" to BigDecimal("1000"))).right()
        coEvery { getQuoteUseCase(any(), request = any()) } returns createQuote().right()
        coEvery { getPriceUseCase(assetId = any(), side = any()) } returns BigDecimal("0.48").right()
        coEvery { checkGeoblockUseCase() } returns PolymarketGeoblock.ALLOWED.right()
        coEvery { signOrderInteractor(request = any()) } returns SIGNED_ORDER.right()
        coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns createPlaceResult().right()
        every { featureToggles.isPolymarketFastOrdersEnabled } returns false
        every { featureToggles.isPolymarketPhaseTwoEnabled } returns false
        every { featureToggles.isPolymarketCryptoUpDownEnabled } returns false
        every { observeSessionKeyWindowUseCase(userWalletId = USER_WALLET_ID) } returns sessionKeyWindow
        coEvery { operationRunner.isInFlight(userWalletId = any(), sessionKeyAddress = any()) } returns false
        coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
            createPosition().right()
    }

    @AfterEach
    fun tearDown() {
        models.forEach(Model::onDestroy)
        models.clear()
    }

    protected fun createAmountModel(
        testScope: TestScope,
        params: PlacePredictionComponent.Params = BUY_PARAMS,
        router: Router = this.router,
    ): PlacePredictionAmountModel {
        val dispatchers = testScope.createTestingCoroutineDispatcherProvider()
        return PlacePredictionAmountModel(
            paramsContainer = MutableParamsContainer(value = params),
            router = router,
            dispatchers = dispatchers,
            quoteEngineFactory = createQuoteEngineFactory(dispatchers = dispatchers, router = router),
            analyticsEventHandler = analyticsEventHandler,
        ).also(models::add)
    }

    protected fun createQuoteEngineFactory(dispatchers: CoroutineDispatcherProvider, router: Router = this.router) =
        object : PlacePredictionQuoteEngine.Factory {
            override fun create(
                params: PlacePredictionComponent.Params,
                uiState: MutableStateFlow<PlacePredictionUM>,
                scope: CoroutineScope,
            ) = PlacePredictionQuoteEngine(
                params = params,
                uiState = uiState,
                scope = scope,
                router = router,
                messageSender = messageSender,
                dispatchers = dispatchers,
                getPredictionOrderMarketUseCase = GetPredictionOrderMarketUseCase(
                    getEvent = getEventUseCase,
                    getSoccerEvent = getSoccerEventUseCase,
                ),
                awaitPredictionOrderWindowEndUseCase = AwaitPredictionOrderWindowEndUseCase(
                    clock = { serverNowMillis() },
                ),
                getPolymarketCollateralCurrencyUseCase = getCollateralCurrencyUseCase,
                getPredictionOrderQuoteUseCase = getQuoteUseCase,
                getPredictionPriceUseCase = getPriceUseCase,
                getPredictionTradingPermissionUseCase = GetPredictionTradingPermissionUseCase(
                    checkGeoblock = checkGeoblockUseCase,
                ),
                getPolymarketPositionUseCase = GetPolymarketPositionUseCase(
                    deriveAddresses = deriveAddressesUseCase,
                    repository = positionsRepository,
                ),
                predictionFundingWindow = fundingWindow,
                predictionAccountStatusSupplier = statusSupplier,
                predictionBalancePoller = balancePoller,
                currentTimeProvider = currentTimeProvider,
                serverClock = { serverNowMillis() },
                featureToggles = featureToggles,
                refreshPredictionDepositRequisitesInteractor = refreshRequisites,
                receiveSheetFactory = PolymarketReceiveSheetFactory(
                    featureToggles = featureToggles,
                    collateralCurrencyFactory = mockk(relaxed = true),
                ),
                walletLinkRetry = PolymarketWalletLinkRetry(
                    getUserWalletUseCase = getUserWalletUseCase,
                    walletDeviceLinkRepository = walletDeviceLinkRepository,
                    ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
                    declines = PolymarketWalletLinkDeclines(),
                ),
                getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
            )
        }

    protected fun activeStatus(
        balance: BigDecimal = BigDecimal("100"),
        depositAddress: String? = DEPOSIT_ADDRESS,
        source: StatusSource = StatusSource.ACTUAL,
    ) = PredictionAccountStatusValue.Active(
        source = source,
        balance = balance,
        fiatRate = BigDecimal.ONE,
        depositCurrency = createCollateralCurrency(),
        depositAddress = depositAddress,
    )

    protected fun prepareOrder(amountModel: PlacePredictionAmountModel): PreparedPrediction {
        val route = slot<PlacePredictionRoute.Summary>()
        every { router.push(capture(route), any()) } returns Unit
        amountModel.onNextClick()
        amountModel.onPause()
        return route.captured.order
    }

    protected fun createSummaryModel(
        testScope: TestScope,
        amountModel: PlacePredictionAmountModel,
    ): PlacePredictionSummaryModel = createSummaryModel(testScope = testScope, order = prepareOrder(amountModel))

    protected fun createSummaryModel(
        testScope: TestScope,
        order: PreparedPrediction,
        router: Router = this.router,
    ): PlacePredictionSummaryModel =
        PlacePredictionSummaryModel(
            paramsContainer = MutableParamsContainer(value = order),
            router = router,
            urlOpener = urlOpener,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
            orderSubmitterFactory = createOrderSubmitterFactory(testScope),
            signingFactory = createSigningFactory(testScope.createTestingCoroutineDispatcherProvider()),
            quoteFreshness = createQuoteFreshness(),
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
        ).also(models::add)

    protected fun createOrderSubmitterFactory(
        testScope: TestScope,
        dispatchers: CoroutineDispatcherProvider = testScope.createTestingCoroutineDispatcherProvider(),
    ) = object : PlacePredictionOrderSubmitter.Factory {
        override fun create(
            params: PlacePredictionComponent.Params,
            uiState: MutableStateFlow<PlacePredictionUM>,
            scope: CoroutineScope,
            closeOrder: () -> Unit,
        ) = PlacePredictionOrderSubmitter(
            params = params,
            uiState = uiState,
            scope = scope,
            closeOrder = closeOrder,
            getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
            sendFeedbackEmailUseCase = sendFeedbackEmailUseCase,
            messageSender = messageSender,
            dispatchers = dispatchers,
            derivePolymarketAddressesUseCase = deriveAddressesUseCase,
            submitPredictionOrderInteractor = SubmitPredictionOrderInteractor(
                signOrder = signOrderInteractor,
                placeOrder = placeOrderUseCase,
                syncShares = mockk(relaxUnitFun = true),
                getSigningRoute = getSigningRoute,
                confirmPreparedSigning = confirmPreparedSigning,
                reportSessionKeyRefused = mockk(relaxUnitFun = true),
                operationRunner = operationRunner,
                clock = { serverNowMillis() },
            ),
            awaitDelayedPredictionOrderUseCase = awaitDelayedOrderUseCase,
            checkPredictionBuyRefusalUseCase = CheckPredictionBuyRefusalUseCase(getBalance = getBalanceInteractor),
            checkPredictionSellRefusalUseCase = CheckPredictionSellRefusalUseCase(
                positionsRepository = positionsRepository,
            ),
            predictionFundingWindow = fundingWindow,
            reportPolymarketOrderUseCase = reportOrderUseCase,
            analyticsEventHandler = analyticsEventHandler,
            featureToggles = featureToggles,
        )
    }

    protected fun createOrderModel(
        testScope: TestScope,
        params: PlacePredictionComponent.Params = BUY_PARAMS,
        router: Router = this.router,
        dispatchers: CoroutineDispatcherProvider = testScope.createTestingCoroutineDispatcherProvider(),
        orderSubmitterFactory: PlacePredictionOrderSubmitter.Factory = createOrderSubmitterFactory(
            testScope = testScope,
            dispatchers = dispatchers,
        ),
    ): PlacePredictionOrderModel = PlacePredictionOrderModel(
        paramsContainer = MutableParamsContainer(value = params),
        router = router,
        urlOpener = urlOpener,
        dispatchers = dispatchers,
        quoteEngineFactory = createQuoteEngineFactory(dispatchers = dispatchers, router = router),
        orderSubmitterFactory = orderSubmitterFactory,
        signingFactory = createSigningFactory(dispatchers = dispatchers),
        quoteFreshness = createQuoteFreshness(),
        analyticsEventHandler = analyticsEventHandler,
    ).also(models::add)

    protected fun createQuoteFreshness() = PlacePredictionQuoteFreshness(
        currentTimeProvider = currentTimeProvider,
        messageSender = messageSender,
        analyticsEventHandler = analyticsEventHandler,
    )

    protected fun createSigningFactory(dispatchers: CoroutineDispatcherProvider) =
        object : PlacePredictionSigning.Factory {
            override fun create(
                userWalletId: UserWalletId,
                uiState: MutableStateFlow<PlacePredictionUM>,
                scope: CoroutineScope,
            ) = PlacePredictionSigning(
                userWalletId = userWalletId,
                uiState = uiState,
                scope = scope,
                getUserWalletUseCase = getUserWalletUseCase,
                featureToggles = featureToggles,
                observePredictionOrderSessionKeyWindowUseCase = observeSessionKeyWindowUseCase,
                serverClock = { serverNowMillis() },
                dispatchers = dispatchers,
            )
        }

    protected fun createStatusModel(
        testScope: TestScope,
        params: PlacePredictionRoute.Status,
        router: Router = this.router,
    ): PlacePredictionStatusModel = PlacePredictionStatusModel(
        paramsContainer = MutableParamsContainer(value = params),
        router = router,
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        derivePolymarketAddressesUseCase = deriveAddressesUseCase,
        positionsRepository = positionsRepository,
    ).also(models::add)

    protected val getCollateralCurrencyUseCase: GetPolymarketCollateralCurrencyUseCase = mockk {
        every { this@mockk.invoke() } returns createCollateralCurrency()
    }

    protected fun hotWallet(): UserWallet = mockk<UserWallet.Hot> {
        every { walletId } returns USER_WALLET_ID
    }

    protected fun coldWallet(): UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns USER_WALLET_ID
    }

    protected fun createCollateralCurrency(): CryptoCurrency.Token {
        val network = Network(
            id = Network.ID(value = NETWORK_RAW_ID, derivationPath = Network.DerivationPath.None),
            name = "Polygon",
            currencySymbol = "POL",
            derivationPath = Network.DerivationPath.None,
            isTestnet = false,
            standardType = Network.StandardType.Unspecified(name = "Polygon"),
            hasFiatFeeRate = true,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        )

        return CryptoCurrency.Token(
            id = CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.TOKEN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkId(rawId = NETWORK_RAW_ID),
                suffix = CryptoCurrency.ID.Suffix.RawID(
                    rawId = PredictionCollateral.RAW_ID.value,
                    contractAddress = PolymarketContracts.COLLATERAL,
                ),
            ),
            network = network,
            name = PolymarketCollateralCurrencyFactory.COLLATERAL_NAME,
            symbol = PolymarketCollateralCurrencyFactory.COLLATERAL_SYMBOL,
            decimals = PolymarketContracts.COLLATERAL_DECIMALS,
            iconUrl = null,
            isCustom = false,
            contractAddress = PolymarketContracts.COLLATERAL,
        )
    }

    protected fun createQuote(
        total: BigDecimal = BigDecimal("10.4"),
        status: PredictionQuoteStatus = PredictionQuoteStatus.FULL,
        isLive: Boolean = false,
    ): PredictionOrderQuote = PredictionOrderQuote(
        status = status,
        side = PredictionOrderSide.BUY,
        shares = BigDecimal("23.2"),
        notional = BigDecimal("10"),
        expectedExecutionAmount = BigDecimal("23.8"),
        averagePrice = BigDecimal("0.42"),
        worstCasePrice = BigDecimal("0.43"),
        fees = PredictionOrderFees(
            market = BigDecimal("0.3"),
            builder = BigDecimal("0.1"),
            total = BigDecimal("0.4"),
        ),
        total = total,
        builderCode = "0xbuilder",
        minOrderSize = BigDecimal("5"),
        minOrderAmount = BigDecimal.ONE,
        tickSize = BigDecimal("0.001"),
        isLive = isLive,
        version = PolymarketMarketVersion.V1,
        exchange = PolymarketContracts.CTF_EXCHANGE,
        signingDomainVersion = "2",
    )

    protected fun createPosition(size: BigDecimal = BigDecimal("51.234567")): PolymarketPosition.Open =
        createPolymarketPosition(assetId = ASSET_ID).copy(
            id = POSITION_ID,
            marketId = MARKET_ID,
            eventId = EVENT_ID,
            size = size,
            isNegRisk = false,
        )

    protected fun createSellQuote(shares: BigDecimal = BigDecimal("12.8")): PredictionOrderQuote = createQuote().copy(
        side = PredictionOrderSide.SELL,
        shares = shares,
        notional = BigDecimal("10.88"),
        expectedExecutionAmount = BigDecimal("11.01"),
        total = BigDecimal("10.48"),
    )

    protected fun createEventEndingAt(end: Instant): PolymarketEvent {
        val event = createEvent()
        return event.copy(markets = event.markets.map { it.copy(endDate = end.toString()) })
    }

    protected fun createEvent(isAcceptingOrders: Boolean = true, conditionId: String? = null): PolymarketEvent =
        createPolymarketEvent(
            id = EVENT_ID,
            markets = listOf(
                createPolymarketMarket(
                    id = MARKET_ID,
                    conditionId = conditionId,
                    eventId = EVENT_ID,
                    isAcceptingOrders = isAcceptingOrders,
                    outcomes = listOf(
                        createPolymarketOutcome(assetId = ASSET_ID, title = "Yes", probability = BigDecimal("0.42")),
                        createPolymarketOutcome(assetId = "asset-2", title = "No", probability = BigDecimal("0.58")),
                    ),
                ),
            ),
        )

    protected companion object {
        const val START_MILLIS = 1_787_300_000_000L
        const val EVENT_ID = "event-1"
        const val MARKET_ID = "market-1"
        const val ASSET_ID = "asset-1"
        const val NETWORK_RAW_ID = "polygon-ecosystem-token"
        val USER_WALLET_ID = UserWalletId("011")
        const val CONDITION_ID = "condition-1"
        val POSITION_ID = PolymarketPositionId(conditionId = CONDITION_ID, assetId = ASSET_ID)
        val BUY_PARAMS = PlacePredictionComponent.Params.Buy(
            userWalletId = USER_WALLET_ID,
            eventId = EVENT_ID,
            marketId = MARKET_ID,
            assetId = ASSET_ID,
        )
        val SELL_PARAMS = PlacePredictionComponent.Params.Sell(
            userWalletId = USER_WALLET_ID,
            positionId = POSITION_ID,
            marketId = MARKET_ID,
        )
        val ADDRESSES: PolymarketAddresses = mockk(relaxed = true)
        val SIGNED_ORDER: PredictionSignedOrder = mockk(relaxed = true)
        val SESSION_ROUTE = PredictionOrderSigningRoute.Session(
            identity = PolymarketClobIdentity.Session(
                address = "0x5e55000000000000000000000000000000000001",
                credentials = PolymarketApiCredentials(apiKey = "session", secret = "c2VjcmV0", passphrase = "pass"),
            ),
        )
        val PREPARED_SIGNING = PreparedSessionKeySigning(
            route = SESSION_ROUTE,
            validUntil = Instant.ofEpochMilli(START_MILLIS) + Duration.ofHours(1) + Duration.ofMinutes(10),
        )
        val SIGNING_CLOSES_AT: Instant = PREPARED_SIGNING.validUntil - Duration.ofMinutes(10)
        val SIGNING_WINDOW = PredictionOrderSessionKeyWindow(prepared = PREPARED_SIGNING, closesAt = SIGNING_CLOSES_AT)

        const val ORDER_ID = "0x6b2e"
        const val ORDER_HASH = "0xa7fea8aa10e918a92ce2cc90c2c02715659dd5e75514be976d33b86fb434955a"

        const val DEPOSIT_ADDRESS = "0xdeposit"
        const val REQUISITES_ADDRESS = "0xbridge"

        val REQUISITES = PolymarketDepositRequisites(
            networks = listOf(
                PolymarketDepositNetwork(
                    chainId = PolymarketContracts.CHAIN_ID.toString(),
                    chainName = "Polygon",
                    family = PolymarketChainFamily.EVM,
                    address = REQUISITES_ADDRESS,
                    tokens = listOf(
                        PolymarketDepositToken(
                            symbol = "USDC",
                            address = PolymarketContracts.USDC_TOKEN_ADDRESS,
                            decimals = 6,
                            minCheckoutUsd = BigDecimal(2),
                        ),
                    ),
                ),
            ),
        )

        fun createPlaceResult(
            makingAmount: BigDecimal? = BigDecimal("10"),
            takingAmount: BigDecimal? = BigDecimal("23.2"),
            status: String? = "matched",
        ) = PredictionPlaceOrderResult(
            isSuccess = true,
            orderId = ORDER_ID,
            status = status,
            makingAmount = makingAmount,
            takingAmount = takingAmount,
            transactionHashes = listOf("0xdead"),
            errorMessage = null,
        )
    }
}

internal fun PlacePredictionOrderModel.tapPlace() = onPlaceClick(confirmedWith = uiState.value.placeButtonStyle)

internal fun PlacePredictionSummaryModel.tapPlace() = onPlaceClick(confirmedWith = uiState.value.placeButtonStyle)