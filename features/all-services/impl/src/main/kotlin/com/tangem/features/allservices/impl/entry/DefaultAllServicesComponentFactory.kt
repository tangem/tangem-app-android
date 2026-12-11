package com.tangem.features.allservices.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.allservices.api.AllServicesComponent
import com.tangem.features.allservices.api.AllServicesFeatureEntry
import javax.inject.Inject

internal class DefaultAllServicesComponentFactory @Inject constructor(
    private val allServicesComponentFactory: AllServicesComponent.Factory,
) : FeatureComponentFactory<AllServicesFeatureEntry> {

    override fun create(context: AppComponentContext, entry: AllServicesFeatureEntry): ComposableContentComponent {
        return allServicesComponentFactory.create(
            context = context,
            params = AllServicesComponent.Params(scrollTo = entry.category),
        )
    }
}