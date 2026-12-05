package com.tangem.features.earn.product.api.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import kotlinx.serialization.Serializable

/** @property params identify the offer, e.g. one of several vaults */
data class EarnProductAnalytics(
    val category: String,
    val product: String,
    val params: Map<String, String> = emptyMap(),
)

fun <T : AnalyticsEvent> T.withOfferParams(analytics: EarnProductAnalytics): T = apply {
    if (analytics.params.isNotEmpty()) withParams(params + analytics.params)
}

/**
 * Preliminary shape: the set of events is not final, so the parameters are an open map of strings.
 * Empty [params] mark a transaction that is not an event, e.g. a vault unwrap.
 */
@Serializable
data class EarnTxAnalytics(
    val params: Map<String, String> = emptyMap(),
    val confirmedParams: Map<String, String> = emptyMap(),
) {
    val isReported: Boolean
        get() = params.isNotEmpty()
}