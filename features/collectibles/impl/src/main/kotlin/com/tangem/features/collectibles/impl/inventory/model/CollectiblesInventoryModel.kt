package com.tangem.features.collectibles.impl.inventory.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.SnackbarMessage
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectibleInventoryListType
import com.tangem.domain.collectibles.usecase.ObserveCollectiblesInventoryUseCase
import com.tangem.domain.collectibles.usecase.RefreshCollectiblesInventoryUseCase
import com.tangem.domain.collectibles.usecase.SearchCollectiblesInventoryUseCase
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.inventory.CollectiblesInventoryComponent
import com.tangem.features.collectibles.impl.inventory.model.converter.CollectiblesInventoryContentConverter
import com.tangem.features.collectibles.impl.inventory.model.converter.CollectiblesInventoryConverter
import com.tangem.features.collectibles.impl.inventory.model.converter.CollectiblesInventoryTabsConverter
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM
import com.tangem.features.collectibles.impl.nftdetails.CollectiblesNftDetailsComponent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.combine6
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Suppress("LongParameterList")
@ModelScoped
internal class CollectiblesInventoryModel @Inject constructor(
    paramsContainer: ParamsContainer,
    observeInventoryUseCase: ObserveCollectiblesInventoryUseCase,
    private val searchInventoryUseCase: SearchCollectiblesInventoryUseCase,
    private val refreshInventoryUseCase: RefreshCollectiblesInventoryUseCase,
    private val router: Router,
    private val messageSender: UiMessageSender,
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
    private var refreshJob: Job? = null

    val uiState: StateFlow<CollectiblesInventoryUM> = combine6(
        flow1 = selectedTab,
        flow2 = observeInventoryUseCase(params.userWalletId, CollectibleInventoryListType.WITH_BUYBACK),
        flow3 = observeInventoryUseCase(params.userWalletId, CollectibleInventoryListType.WITHOUT_BUYBACK),
        flow4 = refreshTrigger,
        flow5 = search,
        flow6 = observeSearchItems(),
    ) { tab, buybackItems, collectionItems, refreshTrigger, search, searchItems ->
        converter.convert(
            selectedTab = tab,
            itemsByTab = mapOf(
                CollectiblesInventoryTab.Buyback to buybackItems,
                CollectiblesInventoryTab.Collection to collectionItems,
            ),
            refreshTrigger = refreshTrigger,
            search = search,
            searchItems = searchItems,
        )
    }.stateIn(
        scope = modelScope,
        started = SharingStarted.Eagerly,
        initialValue = converter.convert(
            selectedTab = selectedTab.value,
            itemsByTab = emptyMap(),
            refreshTrigger = null,
            search = search.value,
            searchItems = emptyList(),
        ),
    )

    init {
        onRefresh()
    }

    fun onRefresh() {
        refresh(trigger = CollectiblesInventoryRefreshTrigger.PullToRefresh)
    }

    fun onSearchCloseClick() {
        search.value = CollectiblesInventorySearch(query = "", isActive = false)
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

    /** Without cards on screen the failure already shows as the error state, so the snackbar would repeat it. */
    private suspend fun refreshInventory() {
        refreshInventoryUseCase(params.userWalletId).onLeft { error ->
            TangemLogger.e("Unable to refresh the collectibles inventory", error.cause)
            if (hasInventoryOnScreen()) {
                messageSender.send(SnackbarMessage(message = resourceReference(R.string.common_something_went_wrong)))
            }
        }
    }

    private fun onTabClick(tab: CollectiblesInventoryTab) {
        selectedTab.value = tab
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
                ownership = CollectiblesNftDetailsComponent.Ownership.Owned,
            ),
        )
    }

    private fun hasInventoryOnScreen(): Boolean = when (uiState.value.content) {
        is CollectiblesInventoryUM.ContentUM.Items, is CollectiblesInventoryUM.ContentUM.Empty -> true
        is CollectiblesInventoryUM.ContentUM.Loading, is CollectiblesInventoryUM.ContentUM.Error -> false
    }
}