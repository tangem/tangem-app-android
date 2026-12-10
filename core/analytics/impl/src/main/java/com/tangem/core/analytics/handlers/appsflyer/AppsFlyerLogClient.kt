package com.tangem.core.analytics.handlers.appsflyer

import com.tangem.core.analytics.AnalyticsEventsLogger
import com.tangem.core.analytics.api.AppsFlyerResponseHandler

internal class AppsFlyerLogClient(responseHandlers: Set<AppsFlyerResponseHandler>) : AppsFlyerAnalyticsClient {

    private val logger = AnalyticsEventsLogger(AppsFlyerAnalyticsHandler.ID)

    init {
        // No SDK runs behind the mock, so nothing would ever answer and the app would wait for it in vain
        responseHandlers.forEach(AppsFlyerResponseHandler::onResponded)
    }

    override fun logEvent(event: String, params: Map<String, String>, numericParams: Map<String, Double>) {
        logger.logEvent(event, params, numericParams)
    }

    override fun setUserId(userId: String) {
        // No-op
    }

    override fun clearUserId() {
        // No-op
    }
}