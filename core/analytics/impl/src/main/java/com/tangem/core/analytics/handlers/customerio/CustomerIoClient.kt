package com.tangem.core.analytics.handlers.customerio

import android.app.Application
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.tangem.utils.logging.TangemLogger
import io.customer.messagingpush.ModuleMessagingPushFCM
import io.customer.sdk.CustomerIO
import io.customer.sdk.CustomerIOConfigBuilder
import io.customer.sdk.data.model.Region

/**
 * Real Customer.io SDK client.
 *
 * Initializes the SDK with the given CDP API key and provides:
 * - User identification (identify / clearIdentify)
 * - Device registration on every app foreground: the SDK fetches the push token only on process start, so a device
 *   removed from the profile on the Customer.io side would not come back on a warm app open
 *
 * Auto-tracking of application lifecycle events is disabled since it is not needed.
 * Auto-tracking of screen views is disabled.
 */
internal class CustomerIoClient(
    application: Application,
    cdpApiKey: String,
) : CustomerIoAnalyticsClient {

    init {
        CustomerIO.initialize(
            CustomerIOConfigBuilder(applicationContext = application, cdpApiKey = cdpApiKey)
                .region(Region.EU)
                .trackApplicationLifecycleEvents(false)
                .autoTrackActivityScreens(false)
                .addCustomerIOModule(ModuleMessagingPushFCM())
                .build(),
        )
        ContextCompat.getMainExecutor(application).execute(::registerDeviceOnEveryForeground)

        TangemLogger.d("CustomerIO SDK initialized")
    }

    override fun setUserId(userId: String) {
        CustomerIO.instance().identify(userId = userId)
    }

    override fun clearUserId() {
        CustomerIO.instance().clearIdentify()
    }

    private fun registerDeviceOnEveryForeground() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START) registerDevice()
            },
        )
    }

    private fun registerDevice() {
        val customerIo = CustomerIO.instance()
        if (customerIo.userId.isNullOrBlank()) return

        // Re-sends the stored token with its type; registerDeviceToken() would drop the type
        customerIo.setDeviceAttributes(emptyMap())
    }
}