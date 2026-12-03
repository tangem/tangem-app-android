package com.tangem.features.polymarket.impl.placeprediction.model

import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.utils.parseBigDecimal
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketCryptoWindow
import com.tangem.domain.polymarket.model.PolymarketCryptoWindowPhase
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketGeoblock
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.flow.PredictionAccountStatusSupplier
import com.tangem.domain.polymarket.flow.PredictionBalancePoller
import com.tangem.domain.polymarket.flow.PredictionFundingWindow
import com.tangem.domain.polymarket.interactor.RefreshPredictionDepositRequisitesInteractor
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderQuoteError
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionPriceError
import com.tangem.domain.polymarket.model.findMarket
import com.tangem.domain.polymarket.model.findOutcome
import com.tangem.domain.polymarket.usecase.CheckPolymarketGeoblockUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketCollateralCurrencyUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketSoccerEventUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionOrderQuoteUseCase
import com.tangem.domain.polymarket.usecase.GetPredictionPriceUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.endInstantOrNull
import com.tangem.features.polymarket.impl.common.resolvePositionOutcomePresentation
import com.tangem.features.polymarket.impl.common.walletlink.PolymarketWalletLinkRetry
import com.tangem.features.polymarket.impl.common.funding.PredictionFundingRequisites
import com.tangem.features.polymarket.impl.main.addfunds.PolymarketReceiveSheetFactory
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.entity.AmountFractionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PreparedPrediction
import com.tangem.features.polymarket.impl.placeprediction.entity.PriceErrorUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SlippageUM
import com.tangem.features.polymarket.impl.placeprediction.entity.TradingPermissionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.canPollPrice
import com.tangem.features.polymarket.impl.placeprediction.entity.enteredAmount
import com.tangem.features.polymarket.impl.placeprediction.entity.isMarketClosed
import com.tangem.features.polymarket.impl.placeprediction.entity.isQuotable
import com.tangem.features.polymarket.impl.placeprediction.entity.isReadyToPlace
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetAddFundsAvailabilityTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetAmountFractionTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetAmountTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetAwaitingFundsTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetBalanceTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetCollateralTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetMarketTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetOutcomePresentationTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetOutcomePriceTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetPositionTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetPriceErrorTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetQuoteLoadingTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetQuoteResultTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetResolutionDateTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetSellPositionStateTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetTradingPermissionTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetWindowEndedTransformer
import com.tangem.features.polymarket.impl.quickorder.model.PolymarketQuickBuyPricing
import com.tangem.features.polymarket.impl.soccer.model.findChildMarket
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import com.tangem.utils.transformer.update
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.math.RoundingMode

internal const val QUOTE_DEBOUNCE_MILLIS = 500L
internal const val QUOTE_POLL_INTERVAL_MILLIS = 3_000L
internal const val RESOLUTION_DATE_WAIT_MILLIS = 3_000L
internal const val WINDOW_END_CHECK_MILLIS = 1_000L

@Suppress("LongParameterList", "TooManyFunctions", "LargeClass")
internal class PlacePredictionQuoteEngine @AssistedInject constructor(
    @Assisted private val params: PlacePredictionComponent.Params,
    @Assisted private val uiState: MutableStateFlow<PlacePredictionUM>,
    @Assisted private val scope: CoroutineScope,
    router: Router,
    messageSender: UiMessageSender,
    private val dispatchers: CoroutineDispatcherProvider,
    private val getPolymarketEventUseCase: GetPolymarketEventUseCase,
    private val getPolymarketSoccerEventUseCase: GetPolymarketSoccerEventUseCase,
    getPolymarketCollateralCurrencyUseCase: GetPolymarketCollateralCurrencyUseCase,
    private val derivePolymarketAddressesUseCase: DerivePolymarketAddressesUseCase,
    private val getPredictionOrderQuoteUseCase: GetPredictionOrderQuoteUseCase,
    private val getPredictionPriceUseCase: GetPredictionPriceUseCase,
    private val checkPolymarketGeoblockUseCase: CheckPolymarketGeoblockUseCase,
    private val positionsRepository: PolymarketPositionsRepository,
    private val predictionFundingWindow: PredictionFundingWindow,
    private val predictionAccountStatusSupplier: PredictionAccountStatusSupplier,
    private val predictionBalancePoller: PredictionBalancePoller,
    private val currentTimeProvider: CurrentTimeProvider,
    private val serverClock: PolymarketServerClock,
    private val featureToggles: PolymarketFeatureToggles,
    refreshPredictionDepositRequisitesInteractor: RefreshPredictionDepositRequisitesInteractor,
    receiveSheetFactory: PolymarketReceiveSheetFactory,
    private val walletLinkRetry: PolymarketWalletLinkRetry,
) {

    private val quoteJobHolder = JobHolder()
    private val tradingAllowanceJobHolder = JobHolder()
    private val positionJobHolder = JobHolder()
    private val resolutionDateJobHolder = JobHolder()
    private val balancePollJobHolder = JobHolder()
    private val windowEndJobHolder = JobHolder()
    private val walletRelinkJobHolder = JobHolder()

    private val activeStatus = MutableStateFlow<PredictionAccountStatusValue.Active?>(value = null)

    private val tradingPermission = MutableStateFlow<TradingPermissionUM?>(value = null)

    val addFunds = PlacePredictionAddFunds(
        userWalletId = params.userWalletId,
        activeStatus = activeStatus,
        router = router,
        messageSender = messageSender,
        receiveSheetFactory = receiveSheetFactory,
        requisites = PredictionFundingRequisites(
            refreshInteractor = refreshPredictionDepositRequisitesInteractor,
            userWalletId = params.userWalletId,
            scope = scope,
        ),
    )

    private var isNegRiskMarket: Boolean? = null

    private var positionId: PolymarketPositionId? = null
    private var tradedAssetId: String = params.assetId
    private var isTradedAssetResolved = params is PlacePredictionComponent.Params.Sell

    private var liveBuyPricing: PolymarketQuickBuyPricing? = null
    private var buyMarket: PolymarketMarket? = null

    private var isResumed = false

    private var isResolutionDateRead = false

    private var isHeld = false

    private var isResumeSkipped = false

    private var windowEndMillis: Long? = params.closesAtMillis
        ?.takeIf { featureToggles.isPolymarketCryptoUpDownEnabled }

    private var watchedWindow: WatchedWindow? = null

    private var isWindowEnded = false

    private var isWalletRelinked = false

    private var hasQuoted = false

    init {
        uiState.update(SetCollateralTransformer(currency = getPolymarketCollateralCurrencyUseCase()))
        when (val params = params) {
            is PlacePredictionComponent.Params.Buy -> {
                params.amount?.let(::enterAmount)
                loadMarket(params = params)
            }
            is PlacePredictionComponent.Params.Sell -> loadPosition(params = params)
        }
        observeAccountStatus()
        observeFundingWindow()
        loadTradingAllowance()
        if (windowEndMillis != null) watchWindowEnd()
    }

    fun onResume(liveBuyPricing: PolymarketQuickBuyPricing? = null) {
        this.liveBuyPricing = liveBuyPricing
        isResumed = true
        if (isHeld) isResumeSkipped = true else resumeSources()
    }

    private fun resumeSources() {
        reloadTradingAllowanceIfUnknown()
        addFunds.retryIfFailed()
        pollBalance()
        if (params is PlacePredictionComponent.Params.Sell) loadPosition(params = params)
        restartQuoteLoop(withDebounce = false)
    }

    private fun pollBalance() {
        predictionBalancePoller.subscribe(userWalletId = params.userWalletId)
            .launchIn(scope)
            .saveIn(balancePollJobHolder)
    }

    fun onPause() {
        isResumed = false
        cancelQuote()
        balancePollJobHolder.cancel()
        if (liveBuyPricing != null && !isHeld) {
            uiState.update { SetAmountTransformer(it.amountValue, it.isAmountFromFraction).transform(it) }
        }
    }

    fun onAmountChange(value: String, isPicked: Boolean = false) {
        uiState.update(SetAmountTransformer(value = value, isAmountFromFraction = isPicked))
        restartQuoteLoop(withDebounce = !isPicked, isUserAction = true)
    }

    private fun enterAmount(amount: BigDecimal) {
        val value = amount.parseBigDecimal(
            decimals = PolymarketConst.COLLATERAL_DISPLAY_DECIMALS,
            roundingMode = RoundingMode.DOWN,
        )
        uiState.update(SetAmountTransformer(value = value, isAmountFromFraction = true))
    }

    fun onFractionClick(fraction: AmountFractionUM) {
        uiState.update(SetAmountFractionTransformer(fraction = fraction))
        restartQuoteLoop(withDebounce = false, isUserAction = true)
    }

    fun applySlippage(percent: BigDecimal) {
        if (uiState.value.slippage.percent.compareTo(percent) == 0) return

        uiState.update { state ->
            SetAmountTransformer(value = state.amountValue)
                .transform(state.copy(slippage = SlippageUM.of(percent = percent), minAmount = null))
        }
        restartQuoteLoop(withDebounce = false, isUserAction = true)
    }

    fun retryQuote() {
        if (isHeld) return
        reloadTradingAllowanceIfUnknown()
        if (reloadPositionIfLost()) return
        cancelQuote()

        restartQuoteLoop(withDebounce = false, isUserAction = true)
    }

    fun prepare(): PreparedPrediction? {
        if (isHeld) return null
        if (liveBuyPricing != null && (!isResumed || endWindowIfDue())) return null

        val state = uiState.value
        val isNegRisk = isNegRiskMarket ?: return null
        if (!state.isReadyToPlace) return null

        cancelQuote()
        return PreparedPrediction(
            params = params,
            state = state,
            isNegRisk = isNegRisk,
            positionId = positionId,
            closesAtMillis = windowEndMillis,
            awaitLiveResolutionDateMillis = ::awaitResolutionDateMillis,
        )
    }

    fun requote() {
        uiState.update { state ->
            SetAmountTransformer(value = state.amountValue, isAmountFromFraction = state.isAmountFromFraction)
                .transform(state)
        }
        restartQuoteLoop(withDebounce = false, isUserAction = true)
    }

    suspend fun <T> holdDuring(block: suspend () -> T): T {
        isHeld = true
        cancelQuote()
        balancePollJobHolder.cancel()
        return try {
            block()
        } finally {
            release()
        }
    }

    private fun release() {
        isHeld = false
        val wasResumeSkipped = isResumeSkipped
        isResumeSkipped = false
        when {
            !isResumed -> Unit
            wasResumeSkipped -> resumeSources()
            else -> {
                pollBalance()
                restartQuoteLoop(withDebounce = false)
            }
        }
    }

    private fun reloadTradingAllowanceIfUnknown() {
        if (tradingPermission.value == TradingPermissionUM.Unknown) loadTradingAllowance()
    }

    private fun loadTradingAllowance() {
        if (tradingAllowanceJobHolder.isActive) return

        uiState.update(SetTradingPermissionTransformer(permission = TradingPermissionUM.Checking))
        scope.launch {
            val permission = withContext(dispatchers.default) {
                when (checkPolymarketGeoblockUseCase().getOrNull()) {
                    PolymarketGeoblock.ALLOWED -> TradingPermissionUM.Allowed
                    PolymarketGeoblock.BLOCKED -> TradingPermissionUM.Restricted
                    PolymarketGeoblock.UNRECOGNIZED_RESPONSE,
                    PolymarketGeoblock.NO_RESPONSE,
                    null,
                    -> TradingPermissionUM.Unknown
                }
            }

            tradingPermission.value = permission
            uiState.update(SetTradingPermissionTransformer(permission = permission))
        }.saveIn(tradingAllowanceJobHolder)
    }

    private fun observeAccountStatus() {
        predictionAccountStatusSupplier(userWalletId = params.userWalletId)
            .onEach { status -> activeStatus.value = status as? PredictionAccountStatusValue.Active }
            .flowOn(dispatchers.default)
            .launchIn(scope)

        activeStatus
            .map { status -> status?.takeIf { it.source == StatusSource.ACTUAL }?.balance }
            .distinctUntilChanged()
            .onEach { balance -> uiState.update(SetBalanceTransformer(balance = balance)) }
            .launchIn(scope)

        if (params.side != PredictionOrderSide.BUY) return

        activeStatus
            .filterNotNull()
            .take(count = 1)
            .onEach { addFunds.prefetch() }
            .launchIn(scope)

        addFunds.isEnabled(permission = tradingPermission)
            .onEach { isEnabled -> uiState.update(SetAddFundsAvailabilityTransformer(isEnabled = isEnabled)) }
            .launchIn(scope)
    }

    private fun observeFundingWindow() {
        predictionFundingWindow.isOpen(userWalletId = params.userWalletId)
            .onEach { isOpen -> uiState.update(SetAwaitingFundsTransformer(isAwaitingFunds = isOpen)) }
            .flowOn(dispatchers.default)
            .launchIn(scope)
    }

    private fun loadMarket(params: PlacePredictionComponent.Params.Buy) {
        scope.launch {
            val event = if (params.market == null) loadEvent(params.eventId) ?: return@launch else null
            val market = params.market ?: event?.markets?.firstOrNull { it.id == params.marketId } ?: return@launch
            val outcome = market.findOutcome(params.assetId) ?: return@launch

            buyMarket = market
            isNegRiskMarket = market.isNegRisk
            tradedAssetId = outcome.assetId
            isTradedAssetResolved = true
            positionId = market.conditionId?.let { PolymarketPositionId(conditionId = it, assetId = outcome.assetId) }

            uiState.update(
                SetMarketTransformer(
                    market = market,
                    outcome = outcome,
                    outcomePresentation = params.outcomePresentation,
                ),
            )
            event?.let(::watchWindow)

            restartQuoteLoop(withDebounce = false)
        }
    }

    private suspend fun loadEvent(eventId: String): PolymarketEvent? = withContext(dispatchers.default) {
        getPolymarketEventUseCase(userWalletId = params.userWalletId, eventId = eventId).getOrNull()
    }

    /**
     * The market of a crypto Up/Down window goes on accepting orders after the window has ended, so the form is
     * closed by the backend's clock; the order itself is refused by the same moment when it is submitted.
     *
     * The clock is read again every second and whenever quoting is about to start: a single wait to the end would
     * be late after the device has slept or the clock has been corrected.
     */
    private fun watchWindow(event: PolymarketEvent) {
        val window = event.cryptoWindow?.takeIf { featureToggles.isPolymarketCryptoUpDownEnabled } ?: return
        val nowMillis = serverClock.nowMillis()
        val watched = WatchedWindow(
            eventId = event.id,
            window = window,
            isOverWhenRead = nowMillis >= window.end.toEpochMilli(),
        )
        watchedWindow = watched

        when {
            isWindowEnded -> uiState.update(
                SetWindowEndedTransformer(liveWindowEventId = watched.liveEventIdAt(nowMillis)),
            )
            windowEndMillis == null -> {
                windowEndMillis = window.end.toEpochMilli()
                watchWindowEnd()
            }
        }
    }

    private fun watchWindowEnd() {
        scope.launch {
            while (!endWindowIfDue()) {
                val leftMillis = (windowEndMillis ?: return@launch) - serverClock.nowMillis()
                delay(timeMillis = leftMillis.coerceIn(minimumValue = 1, maximumValue = WINDOW_END_CHECK_MILLIS))
            }
        }.saveIn(windowEndJobHolder)
    }

    /** @return whether the window of the order is over; the first time it is found so, the form is closed */
    private fun endWindowIfDue(): Boolean {
        val endMillis = windowEndMillis ?: return false
        if (isWindowEnded) return true

        val nowMillis = serverClock.nowMillis()
        if (nowMillis < endMillis) return false

        isWindowEnded = true
        cancelQuote()
        uiState.update(SetWindowEndedTransformer(liveWindowEventId = watchedWindow?.liveEventIdAt(nowMillis)))
        return true
    }

    /** @return whether a fresh read was started, in which case it — not the caller — restarts the loop. */
    private fun reloadPositionIfLost(): Boolean {
        val params = params as? PlacePredictionComponent.Params.Sell ?: return false
        val position = (uiState.value.order as? OrderSideUM.Sell)?.position ?: return false

        if (position is SellPositionUM.Loading || position is SellPositionUM.Held) return false

        uiState.update(SetSellPositionStateTransformer(position = SellPositionUM.Loading))
        loadPosition(params = params)
        return true
    }

    private fun failPosition(position: SellPositionUM) {
        uiState.update(SetSellPositionStateTransformer(position = position))
        restartQuoteLoop(withDebounce = false)
    }

    private fun loadPosition(params: PlacePredictionComponent.Params.Sell) {
        if (positionJobHolder.isActive) return

        scope.launch {
            val addresses = withContext(dispatchers.default) {
                derivePolymarketAddressesUseCase.stored(userWalletId = params.userWalletId)
            }
            if (addresses == null) {
                logger.e("No stored addresses; the screen keeps nothing sellable")
                failPosition(position = SellPositionUM.Unreadable)
                return@launch
            }

            val position = withContext(dispatchers.default) {
                positionsRepository.getPosition(addresses = addresses, id = params.positionId)
            }.fold(
                ifLeft = { error ->
                    logger.e("Position could not be read, the screen keeps nothing sellable: $error")
                    failPosition(position = SellPositionUM.Unreadable)
                    return@launch
                },
                ifRight = { position ->
                    position ?: run {
                        logger.e("Position is not held or not indexed yet; the screen keeps nothing sellable")
                        failPosition(position = SellPositionUM.NotHeld)
                        return@launch
                    }
                },
            )

            isNegRiskMarket = position.isNegRisk

            uiState.update(
                SetPositionTransformer(
                    position = position,
                    outcomePresentation = params.outcomePresentation,
                ),
            )
            loadResolutionDate(position = position)

            restartQuoteLoop(withDebounce = false)
        }.saveIn(positionJobHolder)
    }

    private suspend fun awaitResolutionDateMillis(): Long? {
        withTimeoutOrNull(timeMillis = RESOLUTION_DATE_WAIT_MILLIS) { resolutionDateJobHolder.join() }
            ?: resolutionDateJobHolder.cancel()
        return uiState.value.market.resolutionDateMillis
    }

    private fun loadResolutionDate(position: PolymarketPosition.Open) {
        val eventId = position.eventId ?: return
        if (isResolutionDateRead || resolutionDateJobHolder.isActive) return

        scope.launch {
            val loaded = readSellMarket(position = position, eventId = eventId) ?: return@launch
            val presentation = params.outcomePresentation ?: loaded.presentation
            if (presentation != null) {
                uiState.update(SetOutcomePresentationTransformer(presentation = presentation))
            }
            val endInstant = loaded.market?.endInstantOrNull() ?: return@launch
            isResolutionDateRead = true
            uiState.update(SetResolutionDateTransformer(resolutionDateMillis = endInstant.toEpochMilli()))
        }.saveIn(resolutionDateJobHolder)
    }

    /** A child event of a match cannot be read by its id: its market comes with the match. */
    private suspend fun readSellMarket(position: PolymarketPosition.Open, eventId: String): LoadedSellMarket? {
        val parentEventId = position.parentEventId
        if (parentEventId != null) {
            val match = withContext(dispatchers.default) {
                getPolymarketSoccerEventUseCase(userWalletId = params.userWalletId, eventId = parentEventId).getOrNull()
            } ?: return null
            return LoadedSellMarket(
                market = position.marketId?.let { match.findChildMarket(marketId = it) },
                presentation = match.resolvePositionOutcomePresentation(position, useShortLabel = true),
            )
        }
        val event = loadEvent(eventId) ?: return null
        watchWindow(event = event)
        val market = event.findMarket(position)
        return LoadedSellMarket(
            market = market,
            presentation = event.resolvePositionOutcomePresentation(position),
        )
    }

    private fun cancelQuote() {
        quoteJobHolder.cancel()
    }

    private fun restartQuoteLoop(withDebounce: Boolean, isUserAction: Boolean = false) {
        if (endWindowIfDue()) return
        if (!isResumed || !isTradedAssetResolved || isHeld) return
        if (!uiState.value.canPollPrice()) {
            cancelQuote()
            return
        }

        if (startLiveBuy()) return
        cancelQuote()

        scope.launch {
            if (withDebounce && uiState.value.isQuotable()) delay(timeMillis = QUOTE_DEBOUNCE_MILLIS)

            var canAskToLinkWallet = isUserAction || !hasQuoted
            while (isActive) {
                val canKeepPolling = if (uiState.value.isQuotable()) {
                    if (requestQuote(canAskToLinkWallet = canAskToLinkWallet)) {
                        hasQuoted = true
                        canAskToLinkWallet = false
                    }
                    !uiState.value.quote.isMarketClosed()
                } else {
                    requestPrice()
                }
                if (!canKeepPolling) return@launch
                delay(timeMillis = QUOTE_POLL_INTERVAL_MILLIS)
            }
        }.saveIn(quoteJobHolder)
    }

    private fun startLiveBuy(): Boolean {
        val live = liveBuyPricing ?: return false
        val buy = params as? PlacePredictionComponent.Params.Buy ?: return false
        val market = buyMarket ?: return false
        if (!quoteJobHolder.isActive) {
            uiState.update { SetAmountTransformer(it.amountValue, it.isAmountFromFraction).transform(it) }
            scope.launch {
                live.follow(
                    params = buy,
                    assetId = tradedAssetId,
                    market = market,
                    ui = uiState,
                    onUnauthorized = ::relinkWallet,
                )
            }.saveIn(quoteJobHolder)
        }
        return true
    }

    private suspend fun requestPrice(): Boolean {
        val result = withContext(dispatchers.default) {
            getPredictionPriceUseCase(assetId = tradedAssetId, side = params.side.opposite())
        }

        return result.fold(
            ifLeft = { error ->
                when (error) {
                    PredictionPriceError.MarketClosed -> {
                        uiState.update(SetPriceErrorTransformer(error = PriceErrorUM.MarketClosed))
                        false
                    }
                    PredictionPriceError.InvalidAsset -> {
                        uiState.update(SetPriceErrorTransformer(error = PriceErrorUM.Unknown))
                        false
                    }
                    PredictionPriceError.EmptyBook -> {
                        uiState.update(SetPriceErrorTransformer(error = PriceErrorUM.EmptyBook))
                        true
                    }
                    PredictionPriceError.Network,
                    is PredictionPriceError.Unknown,
                    -> true
                }
            },
            ifRight = { price ->
                uiState.update(SetOutcomePriceTransformer(price = price))
                true
            },
        )
    }

    private suspend fun requestQuote(canAskToLinkWallet: Boolean): Boolean {
        val state = uiState.value
        val amount = state.enteredAmount() ?: return false
        if (!state.isQuotable()) return false

        uiState.update(SetQuoteLoadingTransformer)
        val request = PredictionOrderQuoteRequest(
            marketId = params.marketId,
            assetId = tradedAssetId,
            side = params.side,
            amount = amount,
            slippagePercent = state.slippage.percent,
        )
        val result = withContext(dispatchers.default) {
            getPredictionOrderQuoteUseCase(userWalletId = params.userWalletId, request = request)
        }

        uiState.update(
            SetQuoteResultTransformer(
                result = result,
                request = request,
                receivedAtMillis = currentTimeProvider.nowMillis(),
            ),
        )
        if (canAskToLinkWallet && result.leftOrNull() == PredictionOrderQuoteError.WalletNotAuthorized) relinkWallet()
        return true
    }

    private fun relinkWallet() {
        if (isWalletRelinked) {
            walletLinkRetry.stopAsking(params.userWalletId)
            return
        }
        if (walletRelinkJobHolder.isActive) return

        scope.launch {
            if (walletLinkRetry.relink(params.userWalletId)) {
                isWalletRelinked = true
                cancelQuote()
                restartQuoteLoop(withDebounce = false, isUserAction = true)
            }
        }.saveIn(walletRelinkJobHolder)
    }

    @AssistedFactory
    interface Factory {
        fun create(
            params: PlacePredictionComponent.Params,
            uiState: MutableStateFlow<PlacePredictionUM>,
            scope: CoroutineScope,
        ): PlacePredictionQuoteEngine
    }

    private companion object {
        val logger = TangemLogger.withTag(tag = "PlacePredictionQuoteEngine")
    }
}

private data class LoadedSellMarket(
    val market: PolymarketMarket?,
    val presentation: PolymarketOutcomePresentation?,
)

/**
 * @property isOverWhenRead the window had ended before the backend named the live one, so that name is of a window
 *  after it; named while this window was still to end, it is this window or an earlier one
 */
private class WatchedWindow(
    private val eventId: String,
    private val window: PolymarketCryptoWindow,
    private val isOverWhenRead: Boolean,
) {

    fun liveEventIdAt(nowMillis: Long): String? {
        val live = window.nextWindows.firstOrNull { next ->
            PolymarketCryptoWindowPhase.at(next.start, next.end, nowMillis) == PolymarketCryptoWindowPhase.LIVE
        }
        return live?.eventId ?: window.liveEventId?.takeIf { isOverWhenRead && it != eventId }
    }
}