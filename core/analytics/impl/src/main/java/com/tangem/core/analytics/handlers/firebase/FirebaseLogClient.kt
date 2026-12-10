package com.tangem.core.analytics.handlers.firebase

import com.tangem.core.analytics.AnalyticsEventsLogger

/**
[REDACTED_AUTHOR]
 */
internal class FirebaseLogClient : FirebaseAnalyticsClient {

    private val logger: AnalyticsEventsLogger = AnalyticsEventsLogger(FirebaseAnalyticsHandler.ID)
    private var userId: String? = null

    override fun setUserId(userId: String) {
        this.userId = userId
    }

    override fun clearUserId() {
        this.userId = null
    }

    override fun logEvent(event: String, params: Map<String, String>, numericParams: Map<String, Double>) {
        logger.logEvent(event, params, numericParams)
    }

    override fun logException(error: Throwable, params: Map<String, String>) {
        logger.logException(error, params)
    }
}