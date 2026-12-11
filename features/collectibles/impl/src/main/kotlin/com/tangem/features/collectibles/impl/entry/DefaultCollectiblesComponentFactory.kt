package com.tangem.features.collectibles.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.collectibles.api.CollectiblesEntryComponent
import com.tangem.features.collectibles.api.CollectiblesFeatureEntry
import javax.inject.Inject

internal class DefaultCollectiblesComponentFactory @Inject constructor(
    private val collectiblesEntryComponentFactory: CollectiblesEntryComponent.Factory,
) : FeatureComponentFactory<CollectiblesFeatureEntry> {

    override fun create(context: AppComponentContext, entry: CollectiblesFeatureEntry): ComposableContentComponent {
        return collectiblesEntryComponentFactory.create(
            context = context,
            params = CollectiblesEntryComponent.Params(
                start = CollectiblesEntryComponent.Start.ForWallet(
                    userWalletId = entry.userWalletId,
                    route = entry.startRoute,
                ),
                source = entry.source,
            ),
        )
    }
}