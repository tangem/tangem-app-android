package com.tangem.core.analytics.handlers.firebase

import android.os.Bundle
import androidx.core.os.bundleOf
import com.google.firebase.analytics.ktx.analytics
import com.google.firebase.crashlytics.ktx.crashlytics
import com.google.firebase.crashlytics.recordException
import com.google.firebase.ktx.Firebase
import com.tangem.core.analytics.api.ExceptionLogger
import com.tangem.core.analytics.api.EventLogger
import com.tangem.core.analytics.api.UserIdHolder
import com.tangem.core.analytics.converters.UnderscoreAnalyticsEventConverter

/**
[REDACTED_AUTHOR]
 */
internal interface FirebaseAnalyticsClient : EventLogger, ExceptionLogger, UserIdHolder

internal class FirebaseClient : FirebaseAnalyticsClient {

    private val fbAnalytics = Firebase.analytics
    private val fbCrashlytics = Firebase.crashlytics

    private val eventConverter = UnderscoreAnalyticsEventConverter()

    override fun setUserId(userId: String) {
        Firebase.analytics.setUserId(userId)
    }

    override fun clearUserId() {
        Firebase.analytics.setUserId(null)
    }

    override fun logEvent(event: String, params: Map<String, String>, numericParams: Map<String, Double>) {
        fbAnalytics.logEvent(
            eventConverter.convertEventName(event),
            eventConverter.mergeEventParams(params = params, numericParams = numericParams).toBundle(),
        )
    }

    override fun logException(error: Throwable, params: Map<String, String>) {
        fbCrashlytics.recordException(error) {
            eventConverter.convertEventParams(params)
                .forEach { key(it.key, it.value) }
        }
    }

    private fun Map<String, Any>.toBundle(): Bundle = bundleOf(*this.toList().toTypedArray())
}