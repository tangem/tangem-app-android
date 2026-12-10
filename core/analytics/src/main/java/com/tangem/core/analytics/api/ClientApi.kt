package com.tangem.core.analytics.api

/**
[REDACTED_AUTHOR]
 */
interface EventLogger {
    fun logEvent(
        event: String,
        params: Map<String, String> = emptyMap(),
        numericParams: Map<String, Double> = emptyMap(),
    )
}

interface ExceptionLogger {
    fun logException(error: Throwable, params: Map<String, String> = emptyMap())
}