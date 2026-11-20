package com.tangem.features.collectibles.impl.inventory.model.converter

import arrow.core.Either
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.domain.collectibles.models.CollectiblesError
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryRefreshTrigger
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventorySearch
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryTab
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM
import java.time.Instant

/** `null` while the tab is still loading */
internal typealias InventoryItems = Either<CollectiblesError, List<CollectibleInventoryItem>>?

internal class CollectiblesInventoryConverter(
    private val tabsConverter: CollectiblesInventoryTabsConverter,
    private val contentConverter: CollectiblesInventoryContentConverter,
    private val onSearchQueryChange: (String) -> Unit,
    private val onSearchActiveChange: (Boolean) -> Unit,
    private val onSearchCloseClick: () -> Unit,
) {

    @Suppress("LongParameterList")
    fun convert(
        selectedTab: CollectiblesInventoryTab,
        itemsByTab: Map<CollectiblesInventoryTab, InventoryItems>,
        refreshTrigger: CollectiblesInventoryRefreshTrigger?,
        search: CollectiblesInventorySearch,
        searchItems: List<CollectibleInventoryItem>,
        now: Instant,
    ): CollectiblesInventoryUM {
        return CollectiblesInventoryUM(
            tabs = tabsConverter.convert(selectedTab = selectedTab, itemsByTab = itemsByTab),
            contentKey = if (search.isSearchMode) "search" else selectedTab.name,
            content = if (search.isSearchMode) {
                contentConverter.convertSearch(items = searchItems, now = now)
            } else {
                contentConverter.convert(
                    tab = selectedTab,
                    items = itemsByTab[selectedTab],
                    isReloading = refreshTrigger == CollectiblesInventoryRefreshTrigger.Reload,
                    now = now,
                )
            },
            isRefreshing = refreshTrigger == CollectiblesInventoryRefreshTrigger.PullToRefresh,
            search = TangemSearch.State(
                placeholderText = resourceReference(R.string.common_search),
                query = search.query,
                onQueryChange = onSearchQueryChange,
                isActive = search.isActive,
                onActiveChange = onSearchActiveChange,
                onCloseClick = onSearchCloseClick,
            ),
            isSearchMode = search.isSearchMode,
            isSearchShown = search.isSearchMode || hasItems(itemsByTab),
        )
    }

    private fun hasItems(itemsByTab: Map<CollectiblesInventoryTab, InventoryItems>): Boolean =
        itemsByTab.values.any { items -> !items?.getOrNull().isNullOrEmpty() }
}