package com.tangem.features.polymarket.impl.positiondetails.model

import arrow.core.getOrElse
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketOutcome
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.findMarket
import com.tangem.domain.polymarket.model.findOutcome
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketEventUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketSoccerEventUseCase
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.PolymarketConst
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.common.resolveOutcomePresentation
import com.tangem.features.polymarket.impl.common.resolvePositionOutcomePresentation
import com.tangem.features.polymarket.impl.common.spreadOutcomePresentation
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.positiondetails.PolymarketPositionDetailsComponent
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Content
import com.tangem.features.polymarket.impl.soccer.model.withMatchIcon
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList", "LargeClass")
internal class PolymarketPositionDetailsModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val repository: PolymarketPositionsRepository,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val getEvent: GetPolymarketEventUseCase,
    private val getMatch: GetPolymarketSoccerEventUseCase,
    private val messageSender: UiMessageSender,
    private val regionAccess: PredictionRegionAccess,
    private val urlOpener: UrlOpener,
    polymarketFeatureToggles: PolymarketFeatureToggles,
    getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase,
) : Model() {
    private val params = paramsContainer.require<PolymarketPositionDetailsComponent.Params>()
    private val isPhaseTwoEnabled = polymarketFeatureToggles.isPolymarketPhaseTwoEnabled
    private val converter = PolymarketPositionDetailsConverter()
    private var isResumed = false
    private var loadJob: Job? = null
    private var refreshJob: Job? = null
    private var eventJob: Job? = null
    private var position: PolymarketPosition.Open? = null
    private var hasShownPosition = false
    private var event: PolymarketEvent? = null
    private var match: PolymarketSoccerEvent? = null
    private var matchMarket: PolymarketMarket? = null
    private var isEventSettled = false

    val uiState: StateFlow<PolymarketPositionDetailsUM>
        field = MutableStateFlow(
            PolymarketPositionDetailsUM(
                content = Content.Loading,
                onCloseClick = { router.pop() },
                isPhaseTwoLayout = isPhaseTwoEnabled,
                pullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = { onRefresh() }),
                onMarketClosedSheetDismiss = ::hideMarketClosedSheet,
            ),
        )

    init {
        getBalanceHidingSettingsUseCase.isBalanceHidden()
            .onEach { isBalanceHidden -> uiState.update { it.copy(isBalanceHidden = isBalanceHidden) } }
            .launchIn(modelScope)
    }

    fun onResume() {
        if (isResumed) return
        isResumed = true
        reload()
    }

    fun onPause() {
        isResumed = false
        loadJob?.cancel()
        refreshJob?.cancel()
        eventJob?.cancel()
        setRefreshing(isRefreshing = false)
    }

    private fun reload() {
        if (!isResumed) return
        loadJob?.cancel()
        refreshJob?.cancel()
        eventJob?.cancel()
        setRefreshing(isRefreshing = false)
        val shownSize = position?.size
        position = null
        event = null
        match = null
        matchMarket = null
        isEventSettled = false
        uiState.update { it.copy(content = Content.Loading) }
        loadJob = modelScope.launch {
            val addresses = withContext(dispatchers.default) { deriveAddresses.stored(params.userWalletId) }
            ensureActive()
            if (addresses == null) {
                showError("Stored addresses unavailable")
                return@launch
            }
            for (read in 0 until PolymarketConst.POSITION_INDEXING_READS) {
                val result = withContext(dispatchers.default) { repository.getPosition(addresses, params.positionId) }
                ensureActive()
                val loaded = result.getOrElse { error ->
                    showError(error.toString())
                    return@launch
                }
                when {
                    loaded == null && !hasShownPosition -> {
                        showPosition(null)
                        return@launch
                    }
                    loaded != null && loaded.size != position?.size -> showPosition(loaded)
                }
                val isLastRead = read == PolymarketConst.POSITION_INDEXING_READS - 1
                val isStillIndexing = !isLastRead && (loaded == null || loaded.size == shownSize)
                if (!isStillIndexing) break
                delay(PolymarketConst.POSITION_INDEXING_RETRY_MILLIS)
            }
            if (position == null) showPosition(null)
        }
    }

    private fun onRefresh() {
        if (!isPhaseTwoEnabled || !isResumed || uiState.value.pullToRefreshConfig.isRefreshing) return
        if (position == null || loadJob?.isActive == true) return
        setRefreshing(isRefreshing = true)
        refreshJob = modelScope.launch {
            try {
                val addresses = withContext(dispatchers.default) { deriveAddresses.stored(params.userWalletId) }
                ensureActive()
                if (addresses == null) {
                    TangemLogger.e("Failed to refresh Polymarket position: stored addresses unavailable")
                    return@launch
                }
                val result = withContext(dispatchers.default) { repository.getPosition(addresses, params.positionId) }
                ensureActive()
                result.fold(
                    ifLeft = { error -> TangemLogger.e("Failed to refresh Polymarket position: $error") },
                    ifRight = { loaded -> applyRefreshedPosition(loaded) },
                )
            } finally {
                setRefreshing(isRefreshing = false)
            }
        }
    }

    private suspend fun applyRefreshedPosition(loaded: PolymarketPosition.Open?) {
        if (loaded == null) {
            TangemLogger.i("Refresh returned no position for ${params.positionId}, falling back to reload")
            reload()
            return
        }
        val previous = position
        if (loaded.eventId != previous?.eventId || loaded.parentEventId != previous?.parentEventId) {
            event = null
            match = null
            matchMarket = null
            isEventSettled = false
        }
        position = loaded
        hasShownPosition = true
        publishPosition()
        val eventId = loaded.eventId ?: return
        val parentEventId = loaded.parentEventId
        eventJob?.cancel()
        val isRead = if (parentEventId == null) {
            readEvent(eventId)
        } else {
            readMatchMarket(eventId, parentEventId)
        }
        currentCoroutineContext().ensureActive()
        if (isRead) {
            isEventSettled = true
            publishPosition()
        }
    }

    private fun setRefreshing(isRefreshing: Boolean) {
        uiState.update { state ->
            state.copy(pullToRefreshConfig = state.pullToRefreshConfig.copy(isRefreshing = isRefreshing))
        }
    }

    private fun showPosition(loaded: PolymarketPosition.Open?) {
        if (loaded == null && hasShownPosition) {
            router.pop()
            return
        }
        if (loaded == null) {
            uiState.update { it.copy(content = Content.Unavailable) }
            return
        }
        position = loaded
        hasShownPosition = true
        val isMarketKnown = event?.id == loaded.eventId ||
            loaded.parentEventId != null && match != null && matchMarket?.id == loaded.marketId
        val isEventKnown = isMarketKnown || eventJob?.isActive == true
        val eventId = loaded.eventId
        if (eventId != null && !isEventKnown) loadEvent(eventId = eventId, parentEventId = loaded.parentEventId)
        publishPosition()
    }

    private fun loadEvent(eventId: String, parentEventId: String?) {
        eventJob?.cancel()
        isEventSettled = false
        eventJob = modelScope.launch {
            val isRead = if (parentEventId == null) readEvent(eventId) else readMatchMarket(eventId, parentEventId)
            ensureActive()
            if (!isRead) return@launch
            isEventSettled = true
            publishPosition()
        }
    }

    /** @return false when the position has moved to another event meanwhile, so the answer is of no use */
    private suspend fun readEvent(eventId: String): Boolean {
        val result =
            withContext(dispatchers.default) { getEvent(userWalletId = params.userWalletId, eventId = eventId) }
        val held = position?.takeIf { it.eventId == eventId } ?: return false
        val loaded = result.fold(
            ifLeft = { error ->
                TangemLogger.e("Failed to load position event: $error")
                null
            },
            ifRight = { loadedEvent -> loadedEvent.takeIf { it.id == eventId } },
        )
        if (loaded != null) event = loaded
        val marketId = held.marketId
        if (loaded != null && marketId != null && loaded.findMarket(held) == null) {
            return loadMatchFallback(eventId = eventId, marketId = marketId)
        }
        return true
    }

    private suspend fun loadMatchFallback(eventId: String, marketId: String): Boolean {
        val result = withContext(dispatchers.default) { getMatch(params.userWalletId, eventId) }
        if (position?.eventId != eventId) return false
        val loadedMatch = result.getOrNull() ?: return true
        val market = loadedMatch.findMarket(marketId = marketId) ?: return true
        match = loadedMatch
        matchMarket = market.withMatchIcon(loadedMatch)
        return true
    }

    /** A child event of a match cannot be read by its id: its market comes with the match. */
    private suspend fun readMatchMarket(eventId: String, parentEventId: String): Boolean {
        val result = withContext(dispatchers.default) { getMatch(params.userWalletId, parentEventId) }
        val held = position?.takeIf { it.eventId == eventId && it.parentEventId == parentEventId } ?: return false
        result.fold(
            ifLeft = { TangemLogger.e("Failed to load position match: $it") },
            ifRight = { loadedMatch ->
                match = loadedMatch
                matchMarket = held.marketId
                    ?.let { loadedMatch.findMarket(marketId = it)?.withMatchIcon(loadedMatch) }
            },
        )
        return true
    }

    private fun publishPosition() {
        val loaded = position ?: return
        val content = converter.convert(
            PolymarketPositionDetailsConverter.Input(position = loaded, event = event, match = matchingMatch(loaded)),
        )
        uiState.update { state ->
            state.copy(
                content = content.copy(
                    event = content.event?.copy(onClick = loaded.eventId?.let { { openEvent() } }),
                    information = content.information.copy(onResolutionSourceClick = urlOpener::openUrl),
                    onClosePositionClick = closePositionAction(loaded),
                    onBuyMoreClick = buyMoreAction(loaded),
                ),
            )
        }
    }

    private fun openEvent() {
        val loaded = position ?: return
        val eventId = loaded.eventId ?: return
        val targetEventId = loaded.parentEventId ?: eventId
        val market = eventMarket(loaded)
        router.push(
            PolymarketRoute.EventDetails(
                eventId = targetEventId,
                userWalletId = params.userWalletId,
                marketId = loaded.marketId,
                assetId = market?.findOutcome(loaded)?.assetId ?: loaded.id.assetId,
                analyticsOrigin = PredictionsAnalytics.Origin.PositionDetails,
                analyticsEvent = analyticsEventFor(loaded),
            ),
        )
    }

    private fun closePositionAction(loaded: PolymarketPosition.Open): (() -> Unit)? = when {
        loaded.canClosePosition && loaded.eventId != null && loaded.isMarketTradable -> ::closePosition
        isPhaseTwoEnabled && loaded.hasStatusNotice -> null
        else -> ::showMarketClosedSheet
    }

    /**
     * Whether orders are accepted is read off the event's market, not the position: a position still held in a
     * market's legacy token reports that it accepts no orders while the market itself trades on under its new
     * token.
     */
    private fun buyMoreAction(loaded: PolymarketPosition.Open): (() -> Unit)? {
        val unavailableAction = if (isPhaseTwoEnabled && loaded.hasStatusNotice) null else ::showMarketClosedSheet
        val market = eventMarket(loaded)
        val outcome = market?.findOutcome(loaded)
        val isEventLoading = loaded.eventId != null && !isEventSettled
        return when {
            loaded.marketId == null -> unavailableAction
            market == null && isEventLoading -> {
                if (isPhaseTwoEnabled && loaded.hasStatusNotice && !loaded.isAcceptingOrders) {
                    null
                } else {
                    {}
                }
            }
            market == null || outcome == null -> unavailableAction
            market.isAcceptingOrders -> {
                { buyMore(market = market, outcome = outcome) }
            }
            else -> unavailableAction
        }
    }

    private fun showMarketClosedSheet() {
        uiState.update { it.copy(isMarketClosedSheetShown = true) }
    }

    private fun hideMarketClosedSheet() {
        uiState.update { it.copy(isMarketClosedSheetShown = false) }
    }

    private fun closePosition() {
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        val loaded = position ?: return
        val marketId = loaded.marketId ?: return
        router.push(
            PolymarketRoute.ClosePosition(
                userWalletId = params.userWalletId,
                positionId = loaded.id,
                marketId = marketId,
                closesAtMillis = event?.takeIf { it.id == loaded.eventId }?.cryptoWindow?.end?.toEpochMilli(),
                outcomePresentation = outcomePresentationFor(loaded),
                orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                analyticsEvent = analyticsEventFor(loaded),
                shouldReturnToMainOnFullClose = true,
            ),
        )
    }

    private fun analyticsEventFor(loaded: PolymarketPosition.Open): PredictionsAnalytics.EventProperties {
        val targetEventId = loaded.parentEventId ?: loaded.eventId
        val loadedMatch = matchingMatch(loaded)?.takeIf { it.id == targetEventId }
        if (loadedMatch != null) return PredictionsAnalytics.EventProperties.from(loadedMatch)
        val loadedEvent = event?.takeIf { it.id == targetEventId }
        if (loadedEvent != null) return PredictionsAnalytics.EventProperties.from(loadedEvent)
        return PredictionsAnalytics.EventProperties(id = targetEventId, slug = null, type = loaded.eventType)
    }

    private fun eventMarket(loaded: PolymarketPosition.Open): PolymarketMarket? =
        event?.takeIf { it.id == loaded.eventId }?.findMarket(loaded)
            ?: matchMarket?.takeIf { it.id == loaded.marketId }

    private fun outcomePresentationFor(loaded: PolymarketPosition.Open): PolymarketOutcomePresentation? =
        matchingMatch(loaded)
            ?.resolvePositionOutcomePresentation(loaded, useShortLabel = true)
            ?: event?.takeIf { it.id == loaded.eventId }?.resolvePositionOutcomePresentation(loaded)

    private fun matchingMatch(loaded: PolymarketPosition.Open): PolymarketSoccerEvent? =
        match?.takeIf { loaded.parentEventId != null || matchMarket?.id == loaded.marketId }

    private fun buyMore(market: PolymarketMarket, outcome: PolymarketOutcome) {
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        val loaded = position ?: return
        val eventId = loaded.eventId ?: return
        val presentation = matchingMatch(loaded)
            ?.resolveOutcomePresentation(
                marketId = market.id,
                assetId = outcome.assetId,
                fallbackTitle = outcome.title,
            )
            ?: market.spreadOutcomePresentation(outcome)
        router.push(
            PolymarketRoute.PlacePrediction(
                userWalletId = params.userWalletId,
                eventId = eventId,
                marketId = market.id,
                assetId = outcome.assetId,
                market = market.takeIf { it === matchMarket },
                outcomePresentation = presentation,
                orderOrigin = PredictionsAnalytics.Origin.PositionDetails,
                analyticsEvent = analyticsEventFor(loaded),
            ),
        )
    }

    private fun showError(reason: String) {
        TangemLogger.e("Failed to load Polymarket position: $reason")
        uiState.update { it.copy(content = Content.Error(::reload)) }
    }
}