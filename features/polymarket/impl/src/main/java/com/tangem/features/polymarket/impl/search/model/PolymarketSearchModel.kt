package com.tangem.features.polymarket.impl.search.model

import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.polymarket.PolymarketServerClock
import com.tangem.domain.polymarket.model.PolymarketSearchBatchAction
import com.tangem.domain.polymarket.model.PolymarketSearchBatchingContext
import com.tangem.domain.polymarket.model.PolymarketSearchConfig
import com.tangem.domain.polymarket.model.PolymarketSearchUpdateRequest
import com.tangem.domain.polymarket.usecase.SearchPolymarketEventsUseCase
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.feed.model.PolymarketFeedClock
import com.tangem.features.polymarket.impl.common.feed.model.PolymarketFeedWindowReload
import com.tangem.features.polymarket.impl.common.feed.model.PolymarketWindowList
import com.tangem.features.polymarket.impl.common.feed.model.converter.PolymarketEventUMConverter
import com.tangem.features.polymarket.impl.common.feed.model.nearScreen
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.navigation.kind
import com.tangem.features.polymarket.impl.search.PolymarketSearchComponent
import com.tangem.features.polymarket.impl.search.model.transformer.PolymarketSearchContentTransformer
import com.tangem.features.polymarket.impl.search.ui.state.PolymarketSearchUM
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Model of the events search screen.
 *
 * Search-as-you-type: every settled query — debounced and at least [MIN_QUERY_LENGTH] characters long —
 * restarts the paginated search; a shorter one resets it back to the "start typing" prompt.
 */
@ModelScoped
@Suppress("LongParameterList")
internal class PolymarketSearchModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val router: Router,
    override val dispatchers: CoroutineDispatcherProvider,
    private val messageSender: UiMessageSender,
    private val regionAccess: PredictionRegionAccess,
    searchPolymarketEventsUseCase: SearchPolymarketEventsUseCase,
    polymarketFeatureToggles: PolymarketFeatureToggles,
    serverClock: PolymarketServerClock,
) : Model() {

    private val params = paramsContainer.require<PolymarketSearchComponent.Params>()

    val uiState: StateFlow<PolymarketSearchUM>
        field = MutableStateFlow(
            PolymarketSearchUM(
                query = "",
                onQueryChange = ::onQueryChange,
                onCloseClick = ::onCloseClick,
                content = PolymarketSearchUM.ContentUM.Initial,
            ),
        )

    private val cryptoWindowClock = serverClock.takeIf { polymarketFeatureToggles.isPolymarketCryptoUpDownEnabled }
    private val isResumed = MutableStateFlow(false)
    private val visibleEventIds = MutableStateFlow(emptySet<String>())

    private val eventUMConverter = PolymarketEventUMConverter(
        onEventClick = ::onEventClick,
        onOutcomeClick = ::onOutcomeClick,
        isPhaseTwoEnabled = polymarketFeatureToggles.isPolymarketPhaseTwoEnabled,
        isSportsEnabled = polymarketFeatureToggles.isPolymarketSportsEnabled,
        cryptoWindowClock = cryptoWindowClock,
    )

    // Replays the latest action: a Reload can be dispatched while the pagination is still subscribing,
    // and a shared flow without a replay cache drops what it cannot deliver yet.
    private val actionsFlow = MutableSharedFlow<PolymarketSearchBatchAction>(replay = 1)

    private val searchBatchFlow = searchPolymarketEventsUseCase(
        userWalletId = params.userWalletId,
        context = PolymarketSearchBatchingContext(actionsFlow = actionsFlow, coroutineScope = modelScope),
    )

    private var searchedQuery: String? = null

    private val results = object : PolymarketWindowList {

        override val events: Flow<List<PolymarketEvent>> = searchBatchFlow.state
            .map { state -> state.data.flatMap { it.data }.distinctBy(PolymarketEvent::id) }

        override val visibleEventIds: StateFlow<Set<String>> = this@PolymarketSearchModel.visibleEventIds

        override val isLiveWindowsList = false

        @Volatile
        override var windowsReadAtMillis: Long? = null

        override fun reloadPages() = reloadShownResults()
    }

    init {
        observeQuery()
        observeResults()
        modelScope.launch(dispatchers.default) {
            PolymarketFeedWindowReload(cryptoWindowClock).watch(flowOf(results), isResumed)
        }
    }

    /**
     * Requests the next page once the results are scrolled close enough to their end. Ignored while a page
     * is already on its way, and while the results are empty or broken — those restart via the query.
     */
    fun onLoadMore() {
        modelScope.launch {
            when (val status = searchBatchFlow.state.value.status) {
                is PaginationStatus.Paginating -> {
                    val lastResult = status.lastResult
                    // A failed page is worth another attempt as the user keeps scrolling; a last one is not.
                    val canLoadMore = lastResult !is BatchFetchResult.Success || !lastResult.isLast
                    if (canLoadMore) actionsFlow.emit(BatchAction.LoadMore())
                }
                else -> Unit
            }
        }
    }

    fun onResume() {
        isResumed.value = true
    }

    fun onPause() {
        isResumed.value = false
    }

    fun onVisibleEventsChange(eventIds: Set<String>) {
        visibleEventIds.value = eventIds
    }

    private fun onQueryChange(query: String) {
        uiState.update { it.copy(query = query) }
    }

    @OptIn(FlowPreview::class)
    private fun observeQuery() {
        uiState
            .map { it.query.trim() }
            .distinctUntilChanged()
            .debounce(QUERY_DEBOUNCE_MILLIS)
            .onEach { query ->
                visibleEventIds.value = emptySet()
                results.windowsReadAtMillis = null
                searchedQuery = query.takeIf { it.length >= MIN_QUERY_LENGTH }
                if (query.length >= MIN_QUERY_LENGTH) {
                    actionsFlow.emit(BatchAction.Reload(requestParams = PolymarketSearchConfig(query = query)))
                } else {
                    // The reset alone is not enough: a state that is already empty re-emits nothing,
                    // so the prompt is set directly as well.
                    actionsFlow.emit(BatchAction.Reset)
                    uiState.update { it.copy(content = PolymarketSearchUM.ContentUM.Initial) }
                }
            }
            .launchIn(modelScope)
    }

    private fun observeResults() {
        val eventsNearScreen = combine(results.events, visibleEventIds) { events, visibleIds ->
            events.nearScreen(visibleIds)
        }
        val redraws = PolymarketFeedClock(cryptoWindowClock).observeEvents(eventsNearScreen, isResumed)
        combine(searchBatchFlow.state, redraws) { batchState, _ -> batchState }
            .onEach { batchState ->
                val transformer = PolymarketSearchContentTransformer(
                    batchListState = batchState,
                    isQueryActive = uiState.value.query.trim().length >= MIN_QUERY_LENGTH,
                    eventUMConverter = eventUMConverter,
                    onReloadClick = ::reloadCurrentQuery,
                    onNextPageRetryClick = ::onLoadMore,
                )
                uiState.update(transformer::transform)
            }
            // Building the whole results UM is list-sized work; keep it off the main thread.
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
    }

    private fun reloadShownResults() {
        modelScope.launch {
            val query = searchedQuery ?: return@launch
            val state = searchBatchFlow.state.value
            val keys = state.data.mapTo(mutableSetOf()) { it.key }
            if (keys.isEmpty()) return@launch
            actionsFlow.emit(
                BatchAction.UpdateBatches(
                    keys = keys,
                    updateRequest = PolymarketSearchUpdateRequest(
                        config = PolymarketSearchConfig(query = query),
                        isListComplete = state.status is PaginationStatus.EndOfPagination,
                    ),
                    isAsync = true,
                    operationId = RELOAD_OPERATION_ID,
                ),
            )
        }
    }

    private fun reloadCurrentQuery() {
        modelScope.launch {
            val query = uiState.value.query.trim()
            if (query.length >= MIN_QUERY_LENGTH) {
                actionsFlow.emit(BatchAction.Reload(requestParams = PolymarketSearchConfig(query = query)))
            }
        }
    }

    private fun onCloseClick() {
        router.pop()
    }

    private fun onEventClick(event: PolymarketEvent) {
        router.push(
            PolymarketRoute.EventDetails(
                eventId = event.id,
                userWalletId = params.userWalletId,
                kind = event.kind,
                isCryptoUpDown = event.cryptoWindow != null,
            ),
        )
    }

    private fun onOutcomeClick(eventId: String, marketId: String, assetId: String) {
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        router.push(
            PolymarketRoute.PlacePrediction(
                eventId = eventId,
                userWalletId = params.userWalletId,
                marketId = marketId,
                assetId = assetId,
                orderOrigin = PredictionsAnalytics.OrderOrigin.Search,
            ),
        )
    }

    private companion object {
        const val QUERY_DEBOUNCE_MILLIS = 500L
        const val RELOAD_OPERATION_ID = "polymarket-search-reload"

        // The BFF consistently rejects queries shorter than 3 characters.
        const val MIN_QUERY_LENGTH = 3
    }
}