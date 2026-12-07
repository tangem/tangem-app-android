package com.tangem.features.earn.impl.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.analytics.withOfferParams

internal class EarnNoFundsNoticeAnalytics(private val analyticsEventHandler: AnalyticsEventHandler) {

    private var reported: Notice? = null

    fun onCta(notice: Notice?) {
        if (notice == reported) return
        reported = notice
        notice?.let { shown ->
            analyticsEventHandler.send(
                EarnPickerAnalyticsEvent.NoFundsNotice(token = shown.token, product = shown.analytics.product)
                    .withOfferParams(shown.analytics),
            )
        }
    }

    data class Notice(val token: String, val analytics: EarnProductAnalytics)
}