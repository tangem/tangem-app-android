package com.tangem.features.pushnotificationsettings.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.pushnotificationsettings.component.PushNotificationSettingsComponent
import com.tangem.features.pushnotificationsettings.component.PushNotificationSettingsEntry
import javax.inject.Inject

internal class DefaultPushNotificationSettingsComponentFactory @Inject constructor(
    private val pushNotificationSettingsComponentFactory: PushNotificationSettingsComponent.Factory,
) : FeatureComponentFactory<PushNotificationSettingsEntry> {

    override fun create(
        context: AppComponentContext,
        entry: PushNotificationSettingsEntry,
    ): ComposableContentComponent {
        return pushNotificationSettingsComponentFactory.create(
            context = context,
            params = PushNotificationSettingsComponent.Params(entry.userWalletId),
        )
    }
}