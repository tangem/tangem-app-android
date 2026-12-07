package com.tangem.features.collectibles.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.collectibles.api.CollectiblesChooseWalletFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesEntryComponent
import javax.inject.Inject

internal class DefaultCollectiblesChooseWalletComponentFactory @Inject constructor(
    private val collectiblesEntryComponentFactory: CollectiblesEntryComponent.Factory,
) : FeatureComponentFactory<CollectiblesChooseWalletFeatureEntry> {

    override fun create(
        context: AppComponentContext,
        entry: CollectiblesChooseWalletFeatureEntry,
    ): ComposableContentComponent {
        return collectiblesEntryComponentFactory.create(
            context = context,
            params = CollectiblesEntryComponent.Params(
                start = CollectiblesEntryComponent.Start.ChooseWallet,
                source = entry.source,
            ),
        )
    }
}