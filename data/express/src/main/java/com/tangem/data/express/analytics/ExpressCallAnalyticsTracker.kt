package com.tangem.data.express.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Quotes repeat every few seconds per provider, so one call per flow, provider and endpoint is sent per window. */
@Singleton
class ExpressCallAnalyticsTracker internal constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val featureTogglesManager: FeatureTogglesManager,
    private val elapsedMillis: () -> Long,
) {

    private val lastSampledAt = ConcurrentHashMap<String, Long>()

    @Inject
    constructor(
        analyticsEventHandler: AnalyticsEventHandler,
        featureTogglesManager: FeatureTogglesManager,
    ) : this(
        analyticsEventHandler = analyticsEventHandler,
        featureTogglesManager = featureTogglesManager,
        elapsedMillis = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
    )

    suspend fun <T : Any> track(call: ExpressCall, request: suspend () -> ApiResponse<T>): ApiResponse<T> {
        val isEnabled = featureTogglesManager.isFeatureEnabled(call.flow.toggle)
        val key = "${call.flow.value}:${call.endpoint.value}:${call.providerId}"
        val sampledAt = if (isEnabled) reserveSample(key) else null
        if (sampledAt == null) return request()
        var isCompleted = false
        val response = try {
            request().also { isCompleted = true }
        } finally {
            // Re-quoting cancels in-flight quotes; holding the window for them would drop the slow calls
            if (!isCompleted) lastSampledAt.remove(key, sampledAt)
        }
        analyticsEventHandler.send(
            ExpressCallEvent(
                call = call,
                result = response.toResult(),
                durationMillis = elapsedMillis() - sampledAt,
            ),
        )
        return response
    }

    private fun reserveSample(key: String): Long? {
        val now = elapsedMillis()
        var isReserved = false
        lastSampledAt.compute(key) { _, lastAt ->
            if (lastAt == null || now - lastAt >= SAMPLE_WINDOW_MILLIS) {
                isReserved = true
                now
            } else {
                lastAt
            }
        }
        return now.takeIf { isReserved }
    }

    private fun ApiResponse<*>.toResult(): String = when (this) {
        is ApiResponse.Success -> "OK"
        is ApiResponse.Error -> when (val error = cause) {
            is ApiResponseError.TimeoutException -> "Timeout"
            is ApiResponseError.NetworkException -> "Network"
            is ApiResponseError.HttpException -> "HTTP_${error.code.numericCode}"
            is ApiResponseError.UnknownException -> "Unknown"
        }
    }

    data class ExpressCall(
        val flow: Flow,
        val endpoint: Endpoint,
        val providerId: String,
        val fromNetwork: String,
        val toNetwork: String,
    )

    /** Each flow's calls are sent under that flow's max fee coverage toggle. */
    enum class Flow(val value: String, internal val toggle: FeatureToggles) {
        SWAP("Swap", FeatureToggles.AND_20016_SWAP_MAX_FEE_COVERAGE_ENABLED),
        SEND_WITH_SWAP("Send With Swap", FeatureToggles.AND_16208_SEND_WITH_SWAP_FEE_FOR_SENT_AMOUNT_ENABLED),
    }

    enum class Endpoint(val value: String) {
        QUOTE("Quote"),
        DATA("Data"),
    }

    private companion object {
        const val SAMPLE_WINDOW_MILLIS = 60_000L
    }
}