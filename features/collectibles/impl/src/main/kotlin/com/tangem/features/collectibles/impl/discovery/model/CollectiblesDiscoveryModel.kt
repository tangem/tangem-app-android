package com.tangem.features.collectibles.impl.discovery.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchAction
import com.tangem.domain.collectibles.CollectibleGachaMachinesBatchingContext
import com.tangem.domain.collectibles.models.CollectibleGachaMachineCategories
import com.tangem.domain.collectibles.models.CollectibleGachaMachinesListConfig
import com.tangem.domain.collectibles.usecase.ClearCollectibleGachaMachinesCacheUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachineCategoriesUseCase
import com.tangem.domain.collectibles.usecase.GetCollectibleGachaMachinesBatchFlowUseCase
import com.tangem.features.collectibles.impl.R
import com.tangem.features.collectibles.impl.discovery.CollectiblesDiscoveryComponent
import com.tangem.features.collectibles.impl.discovery.model.converter.CollectiblesDiscoveryPackConverter
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.discovery.model.converter.CollectiblesDiscoveryTabsConverter
import com.tangem.features.collectibles.impl.discovery.model.transformer.CollectiblesDiscoveryContentTransformer
import com.tangem.features.collectibles.impl.discovery.ui.state.CollectiblesDiscoveryUM
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.PaginationStatus
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.JobHolder
import com.tangem.utils.coroutines.saveIn
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@ModelScoped
internal class CollectiblesDiscoveryModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val getCategoriesUseCase: GetCollectibleGachaMachineCategoriesUseCase,
    private val clearMachinesCacheUseCase: ClearCollectibleGachaMachinesCacheUseCase,
    private val analyticsEventHandler: AnalyticsEventHandler,
    paramsContainer: ParamsContainer,
    getMachinesBatchFlowUseCase: GetCollectibleGachaMachinesBatchFlowUseCase,
) : Model() {

    private val params = paramsContainer.require<CollectiblesDiscoveryComponent.Params>()

    val uiState: StateFlow<CollectiblesDiscoveryUM>
        field = MutableStateFlow(buildInitialState())

    private val packConverter = CollectiblesDiscoveryPackConverter(onPackClick = ::onPackClick)
    private val tabsConverter = CollectiblesDiscoveryTabsConverter(onCategoryClick = ::onCategoryClick)

    // Replays the latest action: the first Reload is dispatched while the pagination is still subscribing, and a
    // shared flow without a replay cache drops what it cannot deliver yet.
    private val actionsFlow = MutableSharedFlow<CollectibleGachaMachinesBatchAction>(replay = 1)

    private val machinesBatchFlow = getMachinesBatchFlowUseCase(
        context = CollectibleGachaMachinesBatchingContext(actionsFlow = actionsFlow, coroutineScope = modelScope),
    )

    private var categories: CollectibleGachaMachineCategories? = null
    private val selectedCategoryId: MutableStateFlow<String?> = MutableStateFlow(null)

    private val categoriesJob = JobHolder()

    init {
        observeMachines()
        observeMachinesQuery()
        loadCategories()
    }

    fun onLoadMore() {
        modelScope.launch {
            when (val status = machinesBatchFlow.state.value.status) {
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

    fun closeSearch(): Boolean {
        if (!uiState.value.isSearchMode) return false

        onCloseSearchClick()
        return true
    }

    fun onRefresh() {
        clearMachinesCacheUseCase()

        if (categories == null) {
            loadCategories()
            return
        }

        // reload silent
        modelScope.launch {
            getCategoriesUseCase()
                .onRight { loaded ->
                    applyCategories(loaded)
                    reloadMachines()
                }
                .onLeft { error -> TangemLogger.e("Unable to refresh the collectibles categories", error.cause) }
        }.saveIn(categoriesJob)
    }

    private fun buildInitialState(): CollectiblesDiscoveryUM {
        return CollectiblesDiscoveryUM(
            tabs = CollectiblesDiscoveryUM.TabsUM.Loading,
            content = CollectiblesDiscoveryUM.ContentUM.Loading,
            search = TangemSearch.State(
                placeholderText = resourceReference(R.string.common_search),
                query = "",
                onQueryChange = ::onQueryChange,
                isActive = false,
                onActiveChange = ::onSearchActiveChange,
                onClearClick = ::onClearQueryClick,
                onCloseClick = ::onCloseSearchClick,
            ),
        )
    }

    private fun loadCategories() {
        modelScope.launch {
            uiState.update { state ->
                state.copy(
                    tabs = CollectiblesDiscoveryUM.TabsUM.Loading,
                    content = CollectiblesDiscoveryUM.ContentUM.Loading,
                )
            }

            getCategoriesUseCase()
                .onRight { loaded ->
                    applyCategories(loaded)
                    reloadMachines()
                }
                .onLeft {
                    uiState.update { state ->
                        state.copy(
                            tabs = CollectiblesDiscoveryUM.TabsUM.Hidden,
                            content = CollectiblesDiscoveryUM.ContentUM.Error(
                                message = resourceReference(R.string.collectibles_main_search_load_error),
                                onReloadClick = ::reload,
                            ),
                        )
                    }
                }
        }.saveIn(categoriesJob)
    }

    private fun applyCategories(loaded: CollectibleGachaMachineCategories) {
        categories = loaded
        if (loaded.categories.none { it.id == selectedCategoryId.value }) selectedCategoryId.value = null
        uiState.update { state ->
            state.copy(
                tabs = buildTabs(),
                hasSearchableCatalogue = loaded.totalMachinesQuantity > 0,
            )
        }
    }

    private fun onCategoryClick(categoryId: String?) {
        if (categoryId == selectedCategoryId.value) return
        selectedCategoryId.value = categoryId
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.PacksCategoryChosen(categoryId))
        // Highlight the tapped tab immediately; the list catches up once its first page arrives.
        uiState.update { it.copy(tabs = buildTabs()) }
    }

    private fun reload() {
        if (categories == null) {
            loadCategories()
        } else {
            modelScope.launch { reloadMachines() }
        }
    }

    private fun onNextPageRetryClick() {
        modelScope.launch { actionsFlow.emit(BatchAction.LoadMore()) }
    }

    private suspend fun reloadMachines() {
        val categoryId = if (uiState.value.isSearchMode) {
            ALL_PACKS_CATEGORY
        } else {
            selectedCategoryId.value
        }
        val config = CollectibleGachaMachinesListConfig(
            categoryId = categoryId,
            search = uiState.value.search.query.trim()
                .takeIf(String::isNotEmpty),
        )
        actionsFlow.emit(BatchAction.Reload(requestParams = config))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeMachines() {
        var reloadingShownAt: TimeMark? = null

        machinesBatchFlow.state
            .mapLatest { batchState ->
                reloadingShownAt?.let { shownAt -> delay(MIN_RELOADING_DURATION - shownAt.elapsedNow()) }

                val transformer = CollectiblesDiscoveryContentTransformer(
                    batchListState = batchState,
                    packConverter = packConverter,
                    onReloadClick = ::reload,
                    onNextPageRetryClick = ::onNextPageRetryClick,
                )
                val content = uiState.updateAndGet(transformer::transform).content
                val isReloading = (content as? CollectiblesDiscoveryUM.ContentUM.Content)?.isReloading == true
                val isLoading = content is CollectiblesDiscoveryUM.ContentUM.Loading
                reloadingShownAt = if (isReloading || isLoading) TimeSource.Monotonic.markNow() else null
            }
            // Building the whole rows list is list-sized work; keep it off the main thread.
            .flowOn(dispatchers.default)
            .launchIn(modelScope)
    }

    @OptIn(FlowPreview::class)
    private fun observeMachinesQuery() {
        combine(uiState, selectedCategoryId) { state, selectedCategory ->
            val category = if (state.isSearchMode) ALL_PACKS_CATEGORY else selectedCategory
            category to state.search.query.trim()
        }
            .distinctUntilChanged()
            // Only typing waits: closing search changes the category and clears the query in one update, which must
            // reach the catalogue as a single reload, and the initial pair must come through at once to be dropped.
            .debounce { (_, query) -> if (query.isEmpty()) 0L else QUERY_DEBOUNCE_MILLIS }
            // The initial "" is not a query — the first load is driven by the categories.
            .drop(count = 1)
            .onEach { reloadMachines() }
            .launchIn(modelScope)
    }

    private fun buildTabs(): CollectiblesDiscoveryUM.TabsUM {
        val loaded = categories ?: return CollectiblesDiscoveryUM.TabsUM.Hidden

        return CollectiblesDiscoveryUM.TabsUM.Content(
            tabs = tabsConverter.convert(
                value = CollectiblesDiscoveryTabsConverter.Input(
                    categories = loaded,
                    selectedCategoryId = selectedCategoryId.value,
                ),
            ),
        )
    }

    private fun onQueryChange(query: String) {
        uiState.update { it.copy(search = it.search.copy(query = query)) }
    }

    private fun onSearchActiveChange(isActive: Boolean) {
        uiState.update { it.copy(search = it.search.copy(isActive = isActive)) }
    }

    private fun onClearQueryClick() = onQueryChange(query = "")

    private fun onCloseSearchClick() {
        uiState.update { it.copy(search = it.search.copy(query = "", isActive = false)) }
    }

    private fun onPackClick(externalId: String) {
        params.modelCallbacks.onPackClick(externalId)
    }

    override fun onDestroy() {
        clearMachinesCacheUseCase()
        super.onDestroy()
    }

    private companion object {

        // all packs are represented by `null` category
        private val ALL_PACKS_CATEGORY: String? = null
        private const val QUERY_DEBOUNCE_MILLIS = 500L
        private val MIN_RELOADING_DURATION = 500.milliseconds
    }
}