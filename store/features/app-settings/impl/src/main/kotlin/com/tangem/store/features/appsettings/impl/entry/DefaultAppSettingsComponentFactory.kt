package com.tangem.store.features.appsettings.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.store.features.appsettings.api.AppSettingsComponent
import com.tangem.store.features.appsettings.api.AppSettingsEntry
import javax.inject.Inject

internal class DefaultAppSettingsComponentFactory @Inject constructor(
    private val appSettingsComponentFactory: AppSettingsComponent.Factory,
) : FeatureComponentFactory<AppSettingsEntry> {

    override fun create(context: AppComponentContext, entry: AppSettingsEntry): ComposableContentComponent {
        return appSettingsComponentFactory.create(context = context, params = Unit)
    }
}