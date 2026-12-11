package com.tangem.features.polymarket.impl.crypto.model

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketCryptoPricesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketHeldPositionsUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.feed.model.PolymarketStaleDataReporter
import com.tangem.features.polymarket.impl.common.positions.PolymarketEventPositions
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.crypto.PolymarketCryptoEventComponent
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoChartSetup
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoEventUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderConfig
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Model of the crypto Up/Down event screen. The windows, the prices and the quotes are kept by
 * [PolymarketCryptoEventController]; the model turns its state into the screen's, navigates and shows messages.
 */
@ModelScoped
@Suppress("LongParameterList")
internal class PolymarketCryptoEventModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    getEvent: GetPolymarketEventUseCase,
    observePrices: ObservePolymarketCryptoPricesUseCase,
    observeQuotes: ObservePolymarketLiveQuotesUseCase,
    observeHeldPositions: ObservePolymarketHeldPositionsUseCase,
    private val clock: PolymarketServerClock,
    clockFormat: PolymarketCryptoClockFormat,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val regionAccess: PredictionRegionAccess,
    private val urlOpener: UrlOpener,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
) : Model() {

    private val params = paramsContainer.require<PolymarketCryptoEventComponent.Params>()
    private var isDescriptionExpanded = false
    private var isResumed = false
    private var quickBetAssetId: String? = null
    private var isBalanceHidden = false
    private val staleReporter = PolymarketStaleDataReporter(::showStaleMessage)

    private val controller = PolymarketCryptoEventController(
        scope = modelScope,
        userWalletId = params.userWalletId,
        eventId = params.eventId,
        getEvent = getEvent,
        observePrices = observePrices,
        observeQuotes = observeQuotes,
        positions = PolymarketEventPositions(
            scope = modelScope,
            userWalletId = params.userWalletId,
            observeHeldPositions = observeHeldPositions,
        ),
        clock = clock,
        onStaleData = staleReporter::report,
        onPriceRecovered = staleReporter::reset,
    )

    private val converter = PolymarketCryptoEventUMConverter(
        categoryLabel = params.categoryLabel,
        clockFormat = clockFormat,
        onTabClick = controller::selectWindow,
    )

    val chartSetup = PolymarketCryptoChartSetup(
        timeProvider = clock::nowMillis,
        formatPrice = { price, digits -> PolymarketCryptoPriceFormat.format(BigDecimal.valueOf(price), digits) },
        formatTime = clockFormat::seconds,
    )

    val uiState: StateFlow<PolymarketCryptoEventUM>
        field = MutableStateFlow<PolymarketCryptoEventUM>(PolymarketCryptoEventUM.Loading)

    val quickOrderNavigation = SlotNavigation<PolymarketQuickOrderConfig>()

    init {
        if (!params.isAnalyticsOpenedReported) {
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.EventScreenOpened(
                    origin = params.analyticsOrigin,
                    event = params.analyticsEvent,
                ),
            )
        }
        modelScope.launch { controller.state.collect(::show) }
        modelScope.launch {
            getBalanceHidingSettingsUseCase.isBalanceHidden().collect { isHidden ->
                isBalanceHidden = isHidden
                (controller.state.value as? PolymarketCryptoEventState.Content)?.let(::show)
            }
        }
        controller.load()
    }

    fun onResume() {
        isResumed = true
        if (controller.state.value == PolymarketCryptoEventState.NotUpDown) return openOrdinaryScreen()
        controller.onResume()
    }

    fun onPause() {
        isResumed = false
        onQuickBetDismiss()
        controller.onPause()
    }

    fun onBackClick() = router.pop()

    fun onRetryClick() = controller.load()

    fun onGoToLiveClick() = controller.goToLive()

    fun hasLiveMarket(): Boolean = contentNow()?.let { it.windows.liveTargetAt(it.nowMillis) } != null

    fun onResolutionSourceClick(url: String) = urlOpener.openUrl(url)

    fun onReadMoreClick() {
        isDescriptionExpanded = true
        (controller.state.value as? PolymarketCryptoEventState.Content)?.let(::show)
    }

    /**
     * The button that was tapped was drawn from an earlier state: by now its window may have ended or given way
     * to another one. So the outcome is looked up in the window on screen at this moment.
     */
    fun onOutcomeClick(assetId: String) {
        val content = contentNow() ?: return
        if (content.quickBetOptions(assetId).isEmpty()) return
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())
        quickBetAssetId = assetId
        show(content)
    }

    fun onQuickBetDismiss() {
        quickBetAssetId = null
        contentNow()?.let(::show)
    }

    /**
     * The order sheet is opened for the window on screen at this moment, not the one the menu was drawn from, and
     * only for what that window still offers.
     */
    fun onQuickBetClick(assetId: String, action: PolymarketCryptoQuickBetUM.Action) {
        if (assetId != quickBetAssetId) return
        onQuickBetDismiss()
        val content = contentNow() ?: return
        val shown = content.windows.shown
        val market = shown.markets.firstOrNull() ?: return
        val options = content.quickBetOptions(assetId)
        val windowEndMillis = content.windows.window.end.toEpochMilli()
        val orderOrigin = PredictionsAnalytics.Origin.eventDetails(params.analyticsOrigin.category)
        val analyticsEvent = PredictionsAnalytics.EventProperties.from(shown)
        val order = when (action) {
            is PolymarketCryptoQuickBetUM.Action.Buy -> {
                if (PolymarketCryptoQuickBetOption.CustomAmount !in options) return
                PlacePredictionComponent.Params.Buy(
                    userWalletId = params.userWalletId,
                    eventId = shown.id,
                    marketId = market.id,
                    assetId = assetId,
                    amount = action.amount,
                    closesAtMillis = windowEndMillis,
                    orderOrigin = orderOrigin,
                    analyticsEvent = analyticsEvent,
                )
            }
            PolymarketCryptoQuickBetUM.Action.CashOut -> {
                val position = content.positions[assetId] ?: return
                if (options.none { it is PolymarketCryptoQuickBetOption.CashOut }) return
                PlacePredictionComponent.Params.Sell(
                    userWalletId = params.userWalletId,
                    positionId = position.id,
                    marketId = market.id,
                    closesAtMillis = windowEndMillis,
                    orderOrigin = orderOrigin,
                    analyticsEvent = analyticsEvent,
                )
            }
        }
        quickOrderNavigation.activate(
            PolymarketQuickOrderConfig(order = order, eventTitle = shown.title, windowEndMillis = windowEndMillis),
        )
    }

    /** The state ticks once a second, so a tap is judged by the clock as it stands now. */
    private fun contentNow(): PolymarketCryptoEventState.Content? =
        (controller.state.value as? PolymarketCryptoEventState.Content)?.copy(nowMillis = clock.nowMillis())

    private fun show(state: PolymarketCryptoEventState) {
        when (state) {
            PolymarketCryptoEventState.Loading -> uiState.value = PolymarketCryptoEventUM.Loading
            PolymarketCryptoEventState.Failed -> uiState.value = PolymarketCryptoEventUM.Error
            PolymarketCryptoEventState.NotUpDown -> if (isResumed) openOrdinaryScreen()
            is PolymarketCryptoEventState.Content -> {
                if (quickBetAssetId?.let(state::quickBetOptions)?.isEmpty() == true) quickBetAssetId = null
                uiState.value = converter.convert(
                    state = state,
                    isDescriptionExpanded = isDescriptionExpanded,
                    quickBetAssetId = quickBetAssetId,
                    isBalanceHidden = isBalanceHidden,
                )
            }
        }
    }

    private fun showStaleMessage() {
        messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
    }

    private fun openOrdinaryScreen() {
        router.navigate(transformer = { stack ->
            val current = stack.lastOrNull() as? PolymarketRoute.EventDetails
            if (current?.eventId == params.eventId && current.userWalletId == params.userWalletId) {
                stack.dropLast(1) + current.copy(isCryptoUpDown = false, isAnalyticsOpenedReported = true)
            } else {
                stack
            }
        })
    }
}