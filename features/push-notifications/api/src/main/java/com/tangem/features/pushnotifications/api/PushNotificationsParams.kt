package com.tangem.features.pushnotifications.api

import com.tangem.core.navigation.FeatureEntry

data class PushNotificationsParams(
    val isBottomSheet: Boolean = false,
    val nextRoute: FeatureEntry? = null,
    val modelCallbacks: PushNotificationsModelCallbacks,
    val source: PushNotificationsEntry.Source,
    /** Leave back to the hosting flow instead of finishing the activity. */
    val isBackHandledByHost: Boolean = false,
)