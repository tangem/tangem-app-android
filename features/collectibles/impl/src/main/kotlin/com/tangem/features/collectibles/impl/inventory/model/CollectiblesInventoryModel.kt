package com.tangem.features.collectibles.impl.inventory.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleInventoryListType
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.collectibles.usecase.ObserveCollectiblesInventoryUseCase
import com.tangem.domain.collectibles.usecase.RefreshCollectiblesInventoryUseCase
import com.tangem.domain.collectibles.usecase.SearchCollectiblesInventoryUseCase
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.toAnalyticsTab
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.common.time.CollectiblesClock
import com.tangem.features.collectibles.impl.inventory.CollectiblesInventoryComponent
import com.tangem.features.collectibles.impl.inventory.model.converter.CollectiblesInventoryContentConverter
import com.tangem.features.collectibles.impl.inventory.model.converter.CollectiblesInventoryConverter
import com.tangem.features.collectibles.impl.inventory.model.converter.CollectiblesInventoryTabsConverter
import com.tangem.features.collectibles.impl.inventory.model.converter.InventoryItems
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.combine8
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class CollectiblesInventoryModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val observeInventoryUseCase: ObserveCollectiblesInventoryUseCase,
    private val searchInventoryUseCase: SearchCollectiblesInventoryUseCase,
    private val refreshInventoryUseCase: RefreshCollectiblesInventoryUseCase,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val clock: CollectiblesClock,
    private val analyticsEventHandler: AnalyticsEventHandler,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<CollectiblesInventoryComponent.Params>()

    private val converter = CollectiblesInventoryConverter(
        tabsConverter = CollectiblesInventoryTabsConverter(onTabClick = ::onTabClick),
        contentConverter = CollectiblesInventoryContentConverter(
            onCardClick = ::onCardClick,
            onReloadClick = ::onReloadClick,
        ),
        onSearchQueryChange = ::onSearchQueryChange,
        onSearchActiveChange = ::onSearchActiveChange,
        onSearchCloseClick = ::onSearchCloseClick,
    )

    private val selectedTab = MutableStateFlow(CollectiblesInventoryTab.Buyback)
    private val refreshTrigger = MutableStateFlow<CollectiblesInventoryRefreshTrigger?>(null)
    private val search = MutableStateFlow(CollectiblesInventorySearch(query = "", isActive = false))
    private val isLoadFailed = MutableStateFlow(false)
    private val buybackItems = observeInventory(CollectibleInventoryListType.WITH_BUYBACK)
    private val collectionItems = observeInventory(CollectibleInventoryListType.WITHOUT_BUYBACK)
    private var refreshJob: Job? = null

    val uiState: StateFlow<CollectiblesInventoryUM> = combine8(
        flow1 = selectedTab,
        flow2 = buybackItems,
        flow3 = collectionItems,
        flow4 = isLoadFailed,
        flow5 = refreshTrigger,
        flow6 = search,
        flow7 = observeSearchItems(),
        flow8 = clock.ticks(),
    ) { tab, buybackItems, collectionItems, isLoadFailed, refreshTrigger, search, searchItems, now ->
        converter.convert(
            selectedTab = tab,
            itemsByTab = mapOf(
                CollectiblesInventoryTab.Buyback to buybackItems,
                CollectiblesInventoryTab.Collection to collectionItems,
            ),
            isLoadFailed = isLoadFailed,
            refreshTrigger = refreshTrigger,
            search = search,
            searchItems = searchItems,
            now = now,
        )
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.WhileSubscribed(),
        initialValue = converter.convert(
            selectedTab = selectedTab.value,
            itemsByTab = emptyMap(),
            isLoadFailed = false,
            refreshTrigger = null,
            search = search.value,
            searchItems = emptyList(),
            now = clock.now(),
        ),
    )

    init {
        analyticsEventHandler.send(CollectiblesAnalyticsEvent.InventoryScreenOpened())
        refresh(trigger = CollectiblesInventoryRefreshTrigger.Initial)
    }

    fun onRefresh() {
        refresh(trigger = CollectiblesInventoryRefreshTrigger.PullToRefresh)
    }

    fun onBack() {
        if (search.value.isSearchMode) onSearchCloseClick() else router.pop()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeSearchItems(): Flow<List<CollectibleInventoryItem>> = search
        .flatMapLatest { search ->
            if (search.isSearchMode) {
                searchInventoryUseCase(userWalletId = params.userWalletId, query = search.query)
            } else {
                flowOf(emptyList())
            }
        }

    /** Keeps the last loaded items while nobody collects, so a returning screen shows them instead of loading. */
    private fun observeInventory(type: CollectibleInventoryListType): StateFlow<InventoryItems> {
        return observeInventoryUseCase(params.userWalletId, type)
            .stateIn(scope = modelScope, started = SharingStarted.WhileSubscribed(), initialValue = null)
    }

    private fun onReloadClick() {
        refresh(trigger = CollectiblesInventoryRefreshTrigger.Reload)
    }

    private fun refresh(trigger: CollectiblesInventoryRefreshTrigger) {
        if (refreshJob?.isActive == true) return

        refreshJob = modelScope.launch {
            refreshTrigger.value = trigger
            try {
                refreshInventory()
            } finally {
                refreshTrigger.value = null
            }
        }
    }

    private suspend fun refreshInventory() {
        refreshInventoryUseCase(params.userWalletId)
            .onRight { isLoadFailed.value = false }
            .onLeft { error ->
                TangemLogger.e("Unable to refresh the collectibles inventory", error.cause)
                // Stored cards stay on screen, so only a snackbar tells that they were not refreshed
                if (hasStoredInventory()) {
                    messageSender.send(
                        SnackbarMessage(message = resourceReference(R.string.common_something_went_wrong)),
                    )
                } else {
                    isLoadFailed.value = true
                }
            }
    }

    private suspend fun hasStoredInventory(): Boolean =
        observeInventoryUseCase(params.userWalletId, CollectibleInventoryListType.WITH_BUYBACK).first() != null

    private fun onTabClick(tab: CollectiblesInventoryTab) {
        if (tab != selectedTab.value) {
            analyticsEventHandler.send(CollectiblesAnalyticsEvent.InventoryTabChosen(tab.toAnalyticsTab()))
        }
        selectedTab.value = tab
    }

    private fun onSearchCloseClick() {
        search.value = CollectiblesInventorySearch(query = "", isActive = false)
    }

    private fun onSearchQueryChange(query: String) {
        search.update { it.copy(query = query) }
    }

    private fun onSearchActiveChange(isActive: Boolean) {
        search.update { it.copy(isActive = isActive) }
    }

    private fun onCardClick(nftAddress: String) {
        router.push(
            CollectiblesRoute.NftDetails(
                nftAddress = nftAddress,
                ownership = CollectibleNftOwnership.Owned,
            ),
        )
    }
}