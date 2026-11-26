package com.tangem.features.pushnotifications.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.introduction.IntroductionFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsComponent
import com.tangem.features.pushnotifications.api.PushNotificationsFeatureEntry
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacksStub
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import javax.inject.Inject

internal class DefaultPushNotificationsComponentFactory @Inject constructor(
    private val pushNotificationsComponentFactory: PushNotificationsComponent.Factory,
) : FeatureComponentFactory<PushNotificationsFeatureEntry> {

    override fun create(
        context: AppComponentContext,
        entry: PushNotificationsFeatureEntry,
    ): ComposableContentComponent {
        return pushNotificationsComponentFactory.create(
            context = context,
            params = PushNotificationsParams(
                modelCallbacks = PushNotificationsModelCallbacksStub(),
                source = entry.source,
                nextRoute = entry.nextRoute ?: IntroductionFeatureEntry(),
            ),
        )
    }
}