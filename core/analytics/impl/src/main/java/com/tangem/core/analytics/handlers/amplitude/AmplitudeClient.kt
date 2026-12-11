package com.tangem.core.analytics.handlers.amplitude

import android.app.Application
import com.amplitude.api.Amplitude
import com.amplitude.api.AmplitudeClient
import com.amplitude.api.Identify
import com.tangem.core.analytics.api.EventLogger
import com.tangem.core.analytics.api.UserIdHolder
import com.tangem.core.analytics.AnalyticsEventsLogger
import com.tangem.core.analytics.impl.BuildConfig
import org.json.JSONObject

/**
[REDACTED_AUTHOR]
 */
internal interface AmplitudeAnalyticsClient : EventLogger, UserIdHolder {
    fun setUserProperties(properties: Map<String, String>)
}

internal class AmplitudeClient(
    application: Application,
    key: String,
    private val logger: AnalyticsEventsLogger?,
) : AmplitudeAnalyticsClient {

    private val client: AmplitudeClient = Amplitude.getInstance()

    init {
        client.initialize(application, key)
        client.enableForegroundTracking(application)
        client.enableLogging(BuildConfig.TESTER_MENU_ENABLED)
    }

    override fun setUserId(userId: String) {
        client.setUserId(userId)
    }

    override fun clearUserId() {
        client.setUserId(null)
    }

    override fun setUserProperties(properties: Map<String, String>) {
        val identify = Identify()
        properties.forEach { (key, value) -> identify.set(key, value) }
        client.identify(identify)
    }

    override fun logEvent(event: String, params: Map<String, String>, numericParams: Map<String, Double>) {
        logger?.logEvent(event, params, numericParams)
        client.logEvent(event, ParamsToJSONObjectConverter.convert(params = params, numericParams = numericParams))
    }
}

internal object ParamsToJSONObjectConverter {
    fun convert(params: Map<String, String>, numericParams: Map<String, Double> = emptyMap()): JSONObject =
        JSONObject().apply {
            params.forEach { (key, value) -> put(key, value) }
            numericParams.forEach { (key, value) -> if (value.isFinite()) put(key, value) }
        }
}