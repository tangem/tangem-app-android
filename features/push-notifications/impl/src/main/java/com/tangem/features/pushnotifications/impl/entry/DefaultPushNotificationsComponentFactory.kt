package com.tangem.features.pushnotifications.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.introduction.IntroductionEntry
import com.tangem.features.pushnotifications.api.PushNotificationsComponent
import com.tangem.features.pushnotifications.api.PushNotificationsEntry
import com.tangem.features.pushnotifications.api.PushNotificationsModelCallbacksStub
import com.tangem.features.pushnotifications.api.PushNotificationsParams
import javax.inject.Inject

internal class DefaultPushNotificationsComponentFactory @Inject constructor(
    private val pushNotificationsComponentFactory: PushNotificationsComponent.Factory,
) : FeatureComponentFactory<PushNotificationsEntry> {

    override fun create(context: AppComponentContext, entry: PushNotificationsEntry): ComposableContentComponent {
        return pushNotificationsComponentFactory.create(
            context = context,
            params = PushNotificationsParams(
                modelCallbacks = PushNotificationsModelCallbacksStub(),
                source = entry.source,
                nextRoute = entry.nextRoute ?: IntroductionEntry(),
            ),
        )
    }
}