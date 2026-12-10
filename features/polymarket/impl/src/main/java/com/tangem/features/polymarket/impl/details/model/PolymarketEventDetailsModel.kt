package com.tangem.features.polymarket.impl.details.model

import arrow.core.Either
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.share.ShareManager
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.usecase.ObservePolymarketHeldPositionsUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketPriceHistoryUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.PolymarketUrlBuilder
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalyticsEvent
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM
import com.tangem.features.polymarket.impl.common.positions.PolymarketEventPositions
import com.tangem.features.polymarket.impl.common.positions.PolymarketHeldOutcomes
import com.tangem.features.polymarket.impl.common.positions.conditionIdsByAssetId
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.details.PolymarketEventDetailsComponent
import com.tangem.features.polymarket.impl.details.model.chart.PolymarketEventChartController
import com.tangem.features.polymarket.impl.details.model.transformer.PolymarketEventDetailsContentTransformer
import com.tangem.features.polymarket.impl.details.ui.state.PolymarketEventDetailsUM
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.navigation.isMatchScreenEnabled
import com.tangem.features.polymarket.impl.navigation.kind
import com.tangem.features.polymarket.impl.quickorder.PolymarketEventOrders
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Model of the event-details screen: loads the event with all of its markets, keeps it fresh while the screen
 * is in front of the user and drives the closed-markets / description folds.
 *
 * The shown event is re-requested every [POLL_INTERVAL] and at once when the screen comes back (from the
 * order flow or from the background). A refresh that fails keeps the last event on screen and reports it with
 * a snackbar once, until a refresh succeeds again.
 */
@ModelScoped
@Suppress("LongParameterList")
internal class PolymarketEventDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val getPolymarketEventUseCase: GetPolymarketEventUseCase,
    private val shareManager: ShareManager,
    private val messageSender: UiMessageSender,
    private val regionAccess: PredictionRegionAccess,
    private val urlOpener: UrlOpener,
    private val polymarketFeatureToggles: PolymarketFeatureToggles,
    private val analyticsEventHandler: AnalyticsEventHandler,
    getPriceHistoryUseCase: GetPolymarketPriceHistoryUseCase,
    observeHeldPositions: ObservePolymarketHeldPositionsUseCase,
    observeQuotes: ObservePolymarketLiveQuotesUseCase,
    currentTimeProvider: CurrentTimeProvider,
) : Model() {

    private val params = paramsContainer.require<PolymarketEventDetailsComponent.Params>()

    val uiState: StateFlow<PolymarketEventDetailsUM>
        field = MutableStateFlow<PolymarketEventDetailsUM>(PolymarketEventDetailsUM.Loading)

    private var event: PolymarketEvent? = null
    private var isClosedMarketsExpanded = false
    private var isDescriptionExpanded = false
    private var isResumed = false
    private var isStaleDataReported = false

    private val loadJob = JobHolder()
    private val pollJob = JobHolder()

    private val chartController = PolymarketEventChartController(
        scope = modelScope,
        getHistory = getPriceHistoryUseCase,
        currentTimeProvider = currentTimeProvider,
    )
    val chartState = chartController.state

    private val positions = PolymarketEventPositions(
        scope = modelScope,
        userWalletId = params.userWalletId,
        observeHeldPositions = observeHeldPositions,
        observeQuotes = observeQuotes,
    )

    private val liveQuotes = PolymarketEventDetailsLiveQuotes(
        scope = modelScope,
        observeQuotes = observeQuotes,
    )

    private val orders = PolymarketEventOrders(
        userWalletId = params.userWalletId,
        router = router,
        messageSender = messageSender,
        regionAccess = regionAccess,
        isQuickOrderEnabled = { polymarketFeatureToggles.isPolymarketFastOrdersEnabled },
        orderOrigin = PredictionsAnalytics.Origin.eventDetails(params.analyticsOrigin.category),
    )
    val quickOrderNavigation = orders.quickOrderNavigation

    init {
        if (!params.isAnalyticsOpenedReported) {
            analyticsEventHandler.send(
                PredictionsAnalyticsEvent.EventScreenOpened(
                    origin = params.analyticsOrigin,
                    event = params.analyticsEvent,
                ),
            )
        }
        modelScope.launch {
            positions.state.collect { if (uiState.value is PolymarketEventDetailsUM.Content) refreshContent() }
        }
        modelScope.launch {
            liveQuotes.state.collect {
                if (uiState.value is PolymarketEventDetailsUM.Content) {
                    if (isResumed) updateChart(isRestUpdate = false)
                    refreshContent()
                }
            }
        }
        load()
    }

    fun onChartPeriodChange(id: String) = chartController.selectPeriod(id)

    fun onBackClick() {
        router.pop()
    }

    fun onResume() {
        isResumed = true
        if (redirectToOwnScreen()) return
        chartController.onResume()
        if (uiState.value is PolymarketEventDetailsUM.Content) startPolling(refreshNow = true)
        updateLiveSources()
    }

    fun onPause() {
        isResumed = false
        pollJob.cancel()
        chartController.onPause()
        positions.pause()
        liveQuotes.pause()
    }

    private fun load() {
        pollJob.cancel()
        modelScope.launch {
            uiState.value = PolymarketEventDetailsUM.Loading
            val result = withContext(dispatchers.default) { fetchEventWithSilentRetry() }
            result.fold(
                ifLeft = { uiState.value = PolymarketEventDetailsUM.Error(onRetryClick = ::load) },
                ifRight = { loaded ->
                    showEvent(loaded)
                    if (isResumed && ownScreenRoute() == null) startPolling(refreshNow = false)
                },
            )
        }.saveIn(loadJob)
    }

    private fun startPolling(refreshNow: Boolean) {
        modelScope.launch {
            if (refreshNow) refresh()
            while (true) {
                delay(POLL_INTERVAL)
                refresh()
            }
        }.saveIn(pollJob)
    }

    private suspend fun refresh() {
        val result = withContext(dispatchers.default) { fetchEventWithSilentRetry() }
        result.fold(
            ifLeft = { error ->
                TangemLogger.e("Event details: refresh of ${params.eventId} failed, keeping the last data: $error")
                reportStaleDataOnce()
                chartController.onRefreshFailed()
            },
            ifRight = { loaded ->
                isStaleDataReported = false
                showEvent(loaded)
            },
        )
    }

    private suspend fun fetchEventWithSilentRetry(): Either<PolymarketEventError, PolymarketEvent> {
        val first = getPolymarketEventUseCase(userWalletId = params.userWalletId, eventId = params.eventId)
        if (first.isRight()) return first

        delay(RETRY_DELAY)
        return getPolymarketEventUseCase(userWalletId = params.userWalletId, eventId = params.eventId)
    }

    private fun reportStaleDataOnce() {
        if (isStaleDataReported) return
        isStaleDataReported = true
        messageSender.send(SnackbarMessage(message = resourceReference(R.string.prediction_main_data_outdated)))
    }

    private fun showEvent(loaded: PolymarketEvent) {
        event = loaded
        if (ownScreenRoute() != null) {
            pollJob.cancel()
            chartController.onPause()
            positions.pause()
            positions.follow(emptyMap())
            liveQuotes.pause()
            liveQuotes.follow(emptySet())
            redirectToOwnScreen()
            return
        }
        updateLiveSources()
        updateChart(isRestUpdate = true)
        refreshContent()
    }

    private fun updateChart(isRestUpdate: Boolean) {
        val loaded = event ?: return
        chartController.update(
            event = loaded,
            quotes = if (isTrackingPositions()) liveQuotes.state.value else emptyMap(),
            isRestUpdate = isRestUpdate,
        )
    }

    private fun isTrackingPositions(): Boolean =
        event?.tracksLivePositions(isSportsEnabled = polymarketFeatureToggles.isPolymarketSportsEnabled) == true

    private fun updateLiveSources() {
        val loaded = event
        if (loaded == null || !isTrackingPositions()) {
            positions.pause()
            positions.follow(emptyMap())
            liveQuotes.pause()
            liveQuotes.follow(emptySet())
            return
        }
        positions.follow(loaded.markets.asSequence().conditionIdsByAssetId())
        liveQuotes.follow(loaded.tradableAssetIds())
        if (isResumed) {
            positions.resume()
            liveQuotes.resume()
        }
    }

    private fun heldOutcomes(): PolymarketHeldOutcomes =
        if (isTrackingPositions()) positions.state.value else PolymarketHeldOutcomes()

    /**
     * The route that opens the loaded event on a screen of its own, when it has one. A caller that knew the kind
     * of the event opened that screen at once; this is the way there for the callers that did not.
     */
    private fun ownScreenRoute(): ((PolymarketRoute.EventDetails) -> PolymarketRoute.EventDetails)? {
        val loaded = event ?: return null
        val match = (loaded.kind as? PolymarketEventKind.Match)?.takeIf {
            params.kind != PolymarketEventKind.Event && polymarketFeatureToggles.isMatchScreenEnabled(it.sport)
        }
        return when {
            polymarketFeatureToggles.isPolymarketCryptoUpDownEnabled && loaded.cryptoWindow != null -> { route ->
                route.copy(isCryptoUpDown = true, isAnalyticsOpenedReported = true)
            }
            match != null -> { route -> route.copy(kind = match, isAnalyticsOpenedReported = true) }
            else -> null
        }
    }

    private fun redirectToOwnScreen(): Boolean {
        val toOwnScreen = ownScreenRoute() ?: return false
        if (isResumed) {
            router.navigate(transformer = { stack ->
                val current = stack.lastOrNull() as? PolymarketRoute.EventDetails
                if (current?.eventId == params.eventId && current.userWalletId == params.userWalletId) {
                    stack.dropLast(1) + toOwnScreen(current)
                } else {
                    stack
                }
            })
        }
        return true
    }

    private fun contentTransformer(event: PolymarketEvent): PolymarketEventDetailsContentTransformer {
        return PolymarketEventDetailsContentTransformer(
            event = event,
            categoryLabel = params.categoryLabel,
            isClosedMarketsExpanded = isClosedMarketsExpanded,
            isDescriptionExpanded = isDescriptionExpanded,
            onShareClick = ::onShareClick,
            onOutcomeClick = ::onOutcomeClick,
            isTeamAbbreviationEnabled = polymarketFeatureToggles.isPolymarketPhaseTwoEnabled,
            onClosedMarketsClick = ::onClosedMarketsClick,
            onReadMoreClick = ::onReadMoreClick,
            onResolutionSourceClick = urlOpener::openUrl,
            quotes = if (isTrackingPositions()) liveQuotes.state.value else emptyMap(),
            held = heldOutcomes(),
            onCashOutClick = ::onCashOutClick,
        )
    }

    private fun onShareClick(slug: String) {
        val url = PolymarketUrlBuilder.build(page = PolymarketUrlBuilder.Page.Event(slug = slug))
        shareManager.shareText(text = url)
    }

    private fun onOutcomeClick(marketId: String, assetId: String) {
        val loaded = event
        val market = loaded?.markets?.find { it.id == marketId }
        orders.buy(
            eventTitle = market?.quickOrderTitle(eventTitle = loaded.title)?.takeIf { isTrackingPositions() },
            eventId = params.eventId,
            marketId = marketId,
            assetId = assetId,
            market = null,
            analyticsEvent = loaded?.let(PredictionsAnalytics.EventProperties::from) ?: params.analyticsEvent,
        )
    }

    private fun onCashOutClick(bet: PolymarketBetUM) {
        if (!isTrackingPositions()) return
        val loaded = event
        val market = loaded?.markets?.find { it.id == bet.marketId } ?: return
        val eventTitle = market.quickOrderTitle(eventTitle = loaded.title)
        orders.cashOut(
            eventTitle = eventTitle,
            held = positions.state.value,
            assetId = bet.assetId,
            market = market,
            analyticsEvent = PredictionsAnalytics.EventProperties.from(loaded),
        )
    }

    private fun onClosedMarketsClick() {
        isClosedMarketsExpanded = !isClosedMarketsExpanded
        refreshContent()
    }

    private fun onReadMoreClick() {
        isDescriptionExpanded = true
        refreshContent()
    }

    private fun refreshContent() {
        val loaded = event ?: return
        uiState.value = contentTransformer(event = loaded).transform(prevState = uiState.value)
    }

    private companion object {
        val POLL_INTERVAL = 10.seconds
        val RETRY_DELAY = 2.seconds
    }
}