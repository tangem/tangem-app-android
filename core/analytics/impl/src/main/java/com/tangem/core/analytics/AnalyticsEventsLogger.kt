package com.tangem.core.analytics

import com.tangem.core.analytics.api.EventLogger
import com.tangem.core.analytics.api.ExceptionLogger
import com.tangem.utils.logging.TangemLogger
import org.json.JSONObject

internal class AnalyticsEventsLogger(
    private val name: String,
) : EventLogger, ExceptionLogger {

    override fun logEvent(event: String, params: Map<String, String>, numericParams: Map<String, Double>) {
        TangemLogger.d(prettyPrint(event = event, params = params, numericParams = numericParams))
    }

    override fun logException(error: Throwable, params: Map<String, String>) {
        TangemLogger.e(prettyPrint(event = "error", params = params), error)
    }

    private fun prettyPrint(
        event: String,
        params: Map<String, String>,
        numericParams: Map<String, Double> = emptyMap(),
    ): String {
        val paramsJson = JSONObject()
        params.forEach { (key, value) -> paramsJson.put(key, value) }
        numericParams.forEach { (key, value) -> if (value.isFinite()) paramsJson.put(key, value) }

        return JSONObject()
            .put("client", name)
            .put("event", event)
            .put("params", paramsJson)
            .toString(JSON_INDENT_SPACES)
    }

    private companion object {
        const val JSON_INDENT_SPACES = 3
    }
}