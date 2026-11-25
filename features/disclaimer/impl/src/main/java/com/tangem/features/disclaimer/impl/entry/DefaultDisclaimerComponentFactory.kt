package com.tangem.features.disclaimer.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.disclaimer.api.components.DisclaimerComponent
import com.tangem.features.disclaimer.api.components.DisclaimerEntry
import javax.inject.Inject

internal class DefaultDisclaimerComponentFactory @Inject constructor(
    private val disclaimerComponentFactory: DisclaimerComponent.Factory,
) : FeatureComponentFactory<DisclaimerEntry> {

    override fun create(context: AppComponentContext, entry: DisclaimerEntry): ComposableContentComponent {
        return disclaimerComponentFactory.create(
            context = context,
            params = DisclaimerComponent.Params(
                isTosAccepted = entry.isTosAccepted,
                nextRoute = entry.nextRoute,
            ),
        )
    }
}