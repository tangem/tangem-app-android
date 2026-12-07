package com.tangem.features.feed.rwa.categories

import com.tangem.domain.markets.CoinCategory

/**
 * Parked until the categories the id is resolved against arrive — the tab is normally built by the very
 * deeplink carrying it. The id is spent on the first attempt whether or not it resolves.
 */
internal class DeeplinkCategoryFilter {

    private var categoryId: String? = null
    private var shouldReset: Boolean = false

    /** With [shouldReset] and no [categoryId] the tab is asked for "All", dropping the pick the user made earlier. */
    fun park(categoryId: String?, shouldReset: Boolean = false) {
        this.categoryId = categoryId
        this.shouldReset = shouldReset
    }

    fun take(categories: List<CoinCategory>): CategorySelection? {
        val parked = categoryId
        val isReset = shouldReset
        categoryId = null
        shouldReset = false

        val resolved = categories.resolveDeeplinkSelection(categoryId = parked)

        return resolved ?: CategorySelection().takeIf { isReset }
    }
}