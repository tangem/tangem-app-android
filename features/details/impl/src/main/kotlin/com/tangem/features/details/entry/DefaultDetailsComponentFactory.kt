package com.tangem.features.details.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.details.component.DetailsComponent
import com.tangem.features.details.component.DetailsEntry
import javax.inject.Inject

internal class DefaultDetailsComponentFactory @Inject constructor(
    private val detailsComponentFactory: DetailsComponent.Factory,
) : FeatureComponentFactory<DetailsEntry> {

    override fun create(context: AppComponentContext, entry: DetailsEntry): ComposableContentComponent {
        return detailsComponentFactory.create(
            context = context,
            params = DetailsComponent.Params(entry.userWalletId),
        )
    }
}