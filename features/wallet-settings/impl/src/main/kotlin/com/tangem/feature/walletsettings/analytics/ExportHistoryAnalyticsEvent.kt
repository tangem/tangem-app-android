package com.tangem.feature.walletsettings.analytics

import com.tangem.core.analytics.models.AnalyticsEvent

private const val TRANSACTION_HISTORY_CATEGORY = "Transaction History"

/** The events of the history export block that only the screen knows: the loading sends the rest */
internal sealed class ExportHistoryAnalyticsEvent(event: String) : AnalyticsEvent(
    category = TRANSACTION_HISTORY_CATEGORY,
    event = event,
) {

    /** The tap on the button that shares the report file */
    data object ButtonShare : ExportHistoryAnalyticsEvent(event = "Button - Share")
}