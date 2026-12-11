package com.tangem.core.analytics.handlers.customerio

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.core.app.OnNewIntentProvider
import com.tangem.utils.logging.TangemLogger
import io.customer.messagingpush.util.PushTrackingUtil
import io.customer.sdk.CustomerIO
import io.customer.sdk.events.Metric
import io.customer.sdk.events.TrackMetric

/**
 * Tracks `opened` for a Customer.io push tapped while the activity is alive. The SDK tracks it only when the push
 * creates the activity, and the app draws the notification itself, so the SDK's own click handling never runs.
 *
 * The SDK tracks it on every creation, so a push intent that comes back with a restored or Recents launch would be
 * counted again: such an intent loses its delivery keys before the SDK sees it. This callback is registered in
 * Application.onCreate, before any SDK entry point registers the SDK's own, so it runs first.
 */
internal class CustomerIoPushOpenedObserver : Application.ActivityLifecycleCallbacks {

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        val launchIntent: Intent? = activity.intent
        if (launchIntent != null && !isFreshLaunch(launchIntent, savedInstanceState)) {
            launchIntent.removeExtra(PushTrackingUtil.DELIVERY_ID_KEY)
            launchIntent.removeExtra(PushTrackingUtil.DELIVERY_TOKEN_KEY)
        }

        if (activity !is OnNewIntentProvider) return

        activity.addOnNewIntentListener(::trackOpened)
    }

    private fun isFreshLaunch(intent: Intent, savedInstanceState: Bundle?): Boolean {
        return savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
    }

    private fun trackOpened(intent: Intent) {
        val deliveryId = intent.getStringExtra(PushTrackingUtil.DELIVERY_ID_KEY) ?: return
        val deliveryToken = intent.getStringExtra(PushTrackingUtil.DELIVERY_TOKEN_KEY) ?: return

        runCatching {
            CustomerIO.instance().trackMetric(
                TrackMetric.Push(metric = Metric.Opened, deliveryId = deliveryId, deviceToken = deliveryToken),
            )
        }.onFailure { TangemLogger.e("Customer.io push opened tracking failed", it) }
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}