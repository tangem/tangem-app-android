package com.tangem.features.feed.v2

import androidx.compose.runtime.Immutable
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.models.earn.PreselectedEarnType
import com.tangem.features.feed.nav.FeedTabId

/**
 * Every field is optional and every unknown value degrades rather than fails: no [section] opens the
 * hub's default tab, and a filter the addressed tab cannot resolve leaves that tab unfiltered.
 *
 * @property shouldResetFilters drops the filters the user picked in [section] earlier (the Earn network, the
 *   Crypto or Real assets category), keeping only those this request sets, so an earlier pick does not hide
 *   what was asked for
 * @property source reported with the section entry, even when [section] is already the selected one
 * @property shouldCollapseTopBlocks moves the top blocks away, leaving [section] in full view, as when a block opens it
 */
@Immutable
data class FeedEntryRequest(
    val section: FeedSection? = null,
    val categoryId: String? = null,
    val earnType: PreselectedEarnType? = null,
    val sheet: FeedFilterSheet? = null,
    val isForYou: Boolean = false,
    val shouldResetFilters: Boolean = false,
    val source: AnalyticsParam.ScreensSources? = null,
    val shouldCollapseTopBlocks: Boolean = false,
)

/**
 * Only [tabId]'s tab reads this half of a [FeedEntryRequest], and that same tab clears it — including
 * when it rejects the value as unknown, so an unresolvable filter is not retried.
 */
@Immutable
data class FeedEntryFilter(
    val tabId: FeedTabId,
    val categoryId: String? = null,
    val earnType: PreselectedEarnType? = null,
    val sheet: FeedFilterSheet? = null,
    val shouldResetFilters: Boolean = false,
)