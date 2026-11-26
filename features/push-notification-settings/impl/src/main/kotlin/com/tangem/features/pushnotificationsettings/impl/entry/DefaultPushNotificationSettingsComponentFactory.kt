package com.tangem.features.pushnotificationsettings.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.pushnotificationsettings.component.PushNotificationSettingsComponent
import com.tangem.features.pushnotificationsettings.component.PushNotificationSettingsFeatureEntry
import javax.inject.Inject

internal class DefaultPushNotificationSettingsComponentFactory @Inject constructor(
    private val pushNotificationSettingsComponentFactory: PushNotificationSettingsComponent.Factory,
) : FeatureComponentFactory<PushNotificationSettingsFeatureEntry> {

    override fun create(
        context: AppComponentContext,
        entry: PushNotificationSettingsFeatureEntry,
    ): ComposableContentComponent {
        return pushNotificationSettingsComponentFactory.create(
            context = context,
            params = PushNotificationSettingsComponent.Params(entry.userWalletId),
        )
    }
}