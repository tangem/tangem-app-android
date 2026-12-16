package com.tangem.tap.common.analytics

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.tangem.core.analytics.api.AnalyticsUserPropertiesHandler
import com.tangem.google.GoogleServicesHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Sets the Google Play services status of this device as the `google_services` user property: on app start, so users
 * without a wallet have it too, and from [GoogleServicesTrackingContextObserver] for every wallet the user id switches
 * to.
 */
internal class GoogleServicesUserPropertySetter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPropertiesHandler: AnalyticsUserPropertiesHandler,
) {

    fun set() {
        val status = GoogleServicesHelper.getGoogleServicesStatus(context)
        userPropertiesHandler.setUserProperties(mapOf(KEY to status.toValue()))
    }

    private fun Int.toValue(): String = when (this) {
        ConnectionResult.SUCCESS -> "available"
        ConnectionResult.SERVICE_MISSING -> "missing"
        ConnectionResult.SERVICE_VERSION_UPDATE_REQUIRED -> "update_required"
        ConnectionResult.SERVICE_UPDATING -> "updating"
        ConnectionResult.SERVICE_DISABLED -> "disabled"
        ConnectionResult.SERVICE_INVALID -> "invalid"
        else -> "unknown"
    }

    private companion object {
        const val KEY = "google_services"
    }
}