package com.tangem.domain.polymarket.model

/**
 * A Discovery feed category shown as a tab (BFF `Category`).
 *
 * @property id category id used to filter the events feed (`GET /events?category=<id>`)
 * @property label localized display name
 * @property icon icon named by the BFF `Category.icon` key, `null` when the BFF sends none or a key this build does not know
 */
data class PolymarketCategory(
    val id: Int,
    val label: String,
    val icon: PolymarketCategoryIcon?,
    val subcategories: List<PolymarketCategory> = emptyList(),
    val filters: List<PolymarketCategoryFilter> = emptyList(),
) {

    /**
     * Known filters offered as tabs. Empty when fewer than two are known: the feed is then requested unfiltered.
     *
     * @param areCryptoPeriodsOffered `false` leaves the crypto time filters out, as if they were not known
     */
    fun selectableFilters(areCryptoPeriodsOffered: Boolean): List<PolymarketCategoryFilter> = filters
        .filterNot { filter ->
            filter is PolymarketCategoryFilter.Unknown ||
                filter is PolymarketCategoryFilter.CryptoPeriod && !areCryptoPeriodsOffered
        }
        .takeIf { it.size >= MIN_SELECTABLE_FILTERS }
        .orEmpty()

    private companion object {
        const val MIN_SELECTABLE_FILTERS = 2
    }
}