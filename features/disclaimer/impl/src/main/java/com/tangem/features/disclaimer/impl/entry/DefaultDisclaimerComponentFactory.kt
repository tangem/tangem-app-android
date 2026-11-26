package com.tangem.features.disclaimer.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.disclaimer.api.components.DisclaimerComponent
import com.tangem.features.disclaimer.api.components.DisclaimerFeatureEntry
import javax.inject.Inject

internal class DefaultDisclaimerComponentFactory @Inject constructor(
    private val disclaimerComponentFactory: DisclaimerComponent.Factory,
) : FeatureComponentFactory<DisclaimerFeatureEntry> {

    override fun create(context: AppComponentContext, entry: DisclaimerFeatureEntry): ComposableContentComponent {
        return disclaimerComponentFactory.create(
            context = context,
            params = DisclaimerComponent.Params(
                isTosAccepted = entry.isTosAccepted,
                nextRoute = entry.nextRoute,
            ),
        )
    }
}