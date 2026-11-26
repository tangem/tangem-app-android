package com.tangem.features.welcome.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.welcome.WelcomeComponent as NewWelcomeComponent
import com.tangem.features.welcome.WelcomeFeatureEntry
import javax.inject.Inject

internal class DefaultWelcomeComponentFactory @Inject constructor(
    private val newWelcomeComponentFactory: NewWelcomeComponent.Factory,
) : FeatureComponentFactory<WelcomeFeatureEntry> {

    override fun create(context: AppComponentContext, entry: WelcomeFeatureEntry): ComposableContentComponent {
        return newWelcomeComponentFactory.create(
            context = context,
            params = Unit,
        )
    }
}