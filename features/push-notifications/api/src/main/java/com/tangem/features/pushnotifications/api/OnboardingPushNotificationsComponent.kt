package com.tangem.features.pushnotifications.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent

interface OnboardingPushNotificationsComponent : ComposableContentComponent {

    fun skip()

    data class Params(
        val source: PushNotificationsFeatureEntry.Source,
        val modelCallbacks: PushNotificationsModelCallbacks,
    )

    interface Factory : ComponentFactory<Params, OnboardingPushNotificationsComponent>
}