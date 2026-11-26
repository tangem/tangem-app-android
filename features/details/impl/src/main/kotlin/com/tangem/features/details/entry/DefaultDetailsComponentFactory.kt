package com.tangem.features.details.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.details.component.DetailsComponent
import com.tangem.features.details.component.DetailsFeatureEntry
import javax.inject.Inject

internal class DefaultDetailsComponentFactory @Inject constructor(
    private val detailsComponentFactory: DetailsComponent.Factory,
) : FeatureComponentFactory<DetailsFeatureEntry> {

    override fun create(context: AppComponentContext, entry: DetailsFeatureEntry): ComposableContentComponent {
        return detailsComponentFactory.create(
            context = context,
            params = DetailsComponent.Params(entry.userWalletId),
        )
    }
}