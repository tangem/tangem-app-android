package com.tangem.features.collectibles.impl.inventory.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.models.CollectibleInventoryItem
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryRefreshTrigger
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventorySearch
import com.tangem.features.collectibles.impl.inventory.model.CollectiblesInventoryTab
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM
import com.tangem.features.collectibles.impl.inventory.ui.state.CollectiblesInventoryUM.ContentUM
import java.time.Instant

/** `null` until the inventory is loaded once */
internal typealias InventoryItems = List<CollectibleInventoryItem>?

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
        isLoadFailed: Boolean,
        refreshTrigger: CollectiblesInventoryRefreshTrigger?,
        search: CollectiblesInventorySearch,
        searchItems: List<CollectibleInventoryItem>,
        now: Instant,
    ): CollectiblesInventoryUM {
        val content = if (search.isSearchMode) {
            contentConverter.convertSearch(items = searchItems, now = now)
        } else {
            contentConverter.convert(
                tab = selectedTab,
                items = itemsByTab[selectedTab],
                isLoadFailed = isLoadFailed,
                refreshTrigger = refreshTrigger,
                now = now,
            )
        }
        return CollectiblesInventoryUM(
            tabs = tabsConverter.convert(selectedTab = selectedTab, itemsByTab = itemsByTab),
            contentKey = if (search.isSearchMode) "search" else selectedTab.name,
            content = content,
            isRefreshing = when (refreshTrigger) {
                CollectiblesInventoryRefreshTrigger.PullToRefresh -> true
                // Only cached cards need the indicator: the skeleton and the error state show their own progress
                CollectiblesInventoryRefreshTrigger.Initial -> content is ContentUM.Items
                CollectiblesInventoryRefreshTrigger.Reload, null -> false
            },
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
        itemsByTab.values.any { items -> !items.isNullOrEmpty() }
}